#!/usr/bin/env python3
"""Create the App Store subscriptions in app_store_products.json that do not exist yet.

  app_store_products.py plan    what exists, today's prices and what apply would create (default)
  app_store_products.py apply   create them: names, countries, prices, and their place in the group

A product ID can never be used again once it is created, even after deleting it, so apply is only
run by hand. Prices: the United States gets twice the price of the Premium plan, every other
country Apple's equal price to that, and the countries under "prices" their own. Apply can be run
again: it only adds what is missing. The review screenshot is added in App Store Connect.

Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 and BUNDLE_ID, and PyJWT and cryptography.
"""
import json, os, sys, time, urllib.error, urllib.request
from decimal import Decimal
from pathlib import Path

import jwt

API = "https://api.appstoreconnect.apple.com"
BASE = "USA"
_token = (0.0, "")


def token():
    global _token
    now = int(time.time())
    if now - _token[0] > 600:
        _token = (now, jwt.encode(
            {"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 1200, "aud": "appstoreconnect-v1"},
            os.environ["ASC_KEY_P8"], algorithm="ES256", headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"}))
    return _token[1]


def call(method, path, body=None):
    url = path if path.startswith("https://") else API + path
    request = urllib.request.Request(url, method=method, data=json.dumps(body).encode() if body else None, headers={
        "Authorization": "Bearer " + token(), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request) as response:
            return json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        sys.exit(f"{method} {path.split('?')[0]} -> {error.code}\n{error.read().decode()[:1500]}")


def pages(path):
    """Every item of a list and everything it includes, over all its pages."""
    data, included = [], []
    while path:
        answer = call("GET", path)
        data += answer.get("data") or []
        included += answer.get("included") or []
        path = (answer.get("links") or {}).get("next")
    return data, included


def link(kind, identifier):
    return {"data": {"type": kind, "id": identifier}}


def create(kind, attributes, relationships):
    return call("POST", f"/v1/{kind}", {"data": {"type": kind, "attributes": attributes,
                                                "relationships": relationships}})["data"]


def prices(subscription):
    """Country -> price now."""
    data, included = pages(f"/v1/subscriptions/{subscription}/prices"
                           "?include=territory,subscriptionPricePoint&limit=200")
    points = {i["id"]: i["attributes"]["customerPrice"] for i in included if i["type"] == "subscriptionPricePoints"}
    result = {}
    for item in data:
        r = item["relationships"]
        result[r["territory"]["data"]["id"]] = Decimal(points[r["subscriptionPricePoint"]["data"]["id"]])
    return result


def nearest(subscription, territory, amount):
    """Apple's price point closest to an amount in a country."""
    points, _ = pages(f"/v1/subscriptions/{subscription}/pricePoints?filter[territory]={territory}&limit=200")
    return min(points, key=lambda p: abs(Decimal(p["attributes"]["customerPrice"]) - amount))


def main():
    apply = sys.argv[1:] == ["apply"]
    wanted = json.loads(Path(__file__).with_suffix(".json").read_text())
    app = call("GET", f"/v1/apps?filter[bundleId]={os.environ['BUNDLE_ID']}")["data"][0]["id"]
    groups, _ = pages(f"/v1/apps/{app}/subscriptionGroups?limit=50")
    group = next(g["id"] for g in groups if g["attributes"]["referenceName"] == wanted["group"])

    def existing():
        return {s["attributes"]["productId"]: s
                for s in pages(f"/v1/subscriptionGroups/{group}/subscriptions?limit=50")[0]}

    now = existing()
    for product, item in now.items():
        a, p = item["attributes"], prices(item["id"])
        print(f"{product}: {a['state']}, level {a.get('groupLevel')}, {len(p)} countries, "
              f"USA {p.get('USA')}, TUR {p.get('TUR')}")

    for spec in wanted["subscriptions"]:
        product = spec["productId"]
        model = now[spec["twiceThePriceOf"]]["id"]
        base = 2 * prices(model)[BASE]
        # The price list is the same for every subscription, so the Premium plan's shows it before creating.
        chosen = {BASE: nearest(model, BASE, base)["attributes"]["customerPrice"]}
        chosen.update({t: nearest(model, t, Decimal(v))["attributes"]["customerPrice"]
                       for t, v in spec["prices"].items()})
        print(f"\n{product}: {'exists' if product in now else 'to create'}, {spec['period']}, "
              + ", ".join(f"{t} {v}" for t, v in chosen.items()) + ", elsewhere Apple's equal price")
        if not apply:
            continue

        item = now.get(product) or create("subscriptions", {
            "name": spec["name"], "productId": product, "subscriptionPeriod": spec["period"],
            "familySharable": False, "groupLevel": 1}, {"group": link("subscriptionGroups", group)})
        identifier = item["id"]
        done = {l["attributes"]["locale"]
                for l in pages(f"/v1/subscriptions/{identifier}/subscriptionLocalizations?limit=50")[0]}
        for locale, texts in spec["localizations"].items():
            if locale not in done:
                create("subscriptionLocalizations", {"locale": locale, **texts},
                       {"subscription": link("subscriptions", identifier)})
        territories = [t["id"] for t in pages("/v1/territories?limit=200")[0]]
        create("subscriptionAvailabilities", {"availableInNewTerritories": True}, {
            "subscription": link("subscriptions", identifier),
            "availableTerritories": {"data": [{"type": "territories", "id": t} for t in territories]}})

        point = nearest(identifier, BASE, base)
        points = {BASE: point["id"]}
        for equal in pages(f"/v1/subscriptionPricePoints/{point['id']}/equalizations?include=territory&limit=200")[0]:
            points[equal["relationships"]["territory"]["data"]["id"]] = equal["id"]
        for territory, amount in spec["prices"].items():
            points[territory] = nearest(identifier, territory, Decimal(amount))["id"]
        have = prices(identifier)
        for territory, price in points.items():
            if territory not in have:
                create("subscriptionPrices", {"startDate": None}, {
                    "subscription": link("subscriptions", identifier), "territory": link("territories", territory),
                    "subscriptionPricePoint": link("subscriptionPricePoints", price)})
        print(f"  ready: {len(prices(identifier))} countries priced, {len(territories)} available")

    if apply:
        # Premium Plus above Premium, so moving to it is an upgrade that starts at once.
        plus = {spec["productId"] for spec in wanted["subscriptions"]}
        for product, item in existing().items():
            level = 1 if product in plus else 2
            if item["attributes"].get("groupLevel") != level:
                call("PATCH", f"/v1/subscriptions/{item['id']}", {"data": {
                    "type": "subscriptions", "id": item["id"], "attributes": {"groupLevel": level}}})
        for product, item in existing().items():
            print(f"{product}: {item['attributes']['state']}, level {item['attributes'].get('groupLevel')}")


main()
