#!/usr/bin/env python3
"""Bring the App Store subscriptions in line with app_store_products.json: create the missing ones
and set the prices and the levels in the group.

  app_store_products.py plan    what exists and what apply would change (default)
  app_store_products.py apply   change it

A product ID can never be used again once it is created, even after deleting it, so apply is only
run by hand. Prices: the United States and the other countries named under "prices" get those, every
other country Apple's equal price to the American one. Apply can be run again: it only changes what
differs. A change Apple refuses (for example while a product is in review) is reported and the rest
goes on. A product without a review screenshot gets the picture under "reviewScreenshot".

Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 and BUNDLE_ID, and PyJWT and cryptography.
"""
import hashlib, json, os, sys, time, urllib.error, urllib.request
from decimal import Decimal
from pathlib import Path

import jwt

API = "https://api.appstoreconnect.apple.com"
BASE = "USA"
_token = (0.0, "")


class Refused(Exception):
    pass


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
        raise Refused(f"{method} {path.split('?')[0]} -> {error.code}: {error.read().decode()[:700]}")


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


def has_screenshot(subscription):
    try:
        return bool(call("GET", f"/v1/subscriptions/{subscription}/appStoreReviewScreenshot").get("data"))
    except Refused as error:
        if " -> 404" in str(error):
            return False
        raise


def add_screenshot(subscription, path):
    """Reserve, upload in the parts Apple asks for, and confirm."""
    picture = path.read_bytes()
    kind = "subscriptionAppStoreReviewScreenshots"
    shot = create(kind, {"fileName": path.name, "fileSize": len(picture)},
                  {"subscription": link("subscriptions", subscription)})
    for part in shot["attributes"]["uploadOperations"]:
        request = urllib.request.Request(
            part["url"], method=part["method"], data=picture[part["offset"]:part["offset"] + part["length"]],
            headers={h["name"]: h["value"] for h in part["requestHeaders"]})
        urllib.request.urlopen(request).close()
    call("PATCH", f"/v1/{kind}/{shot['id']}", {"data": {"type": kind, "id": shot["id"], "attributes": {
        "uploaded": True, "sourceFileChecksum": hashlib.md5(picture).hexdigest()}}})


def wanted_prices(subscription, spec):
    """Country -> (price, price point) for every country."""
    base = nearest(subscription, BASE, Decimal(spec["prices"][BASE]))
    result = {BASE: base}
    for equal in pages(f"/v1/subscriptionPricePoints/{base['id']}/equalizations?include=territory&limit=200")[0]:
        result[equal["relationships"]["territory"]["data"]["id"]] = equal
    for territory, amount in spec["prices"].items():
        result[territory] = nearest(subscription, territory, Decimal(amount))
    return {t: (Decimal(p["attributes"]["customerPrice"]), p["id"]) for t, p in result.items()}


def main():
    apply = sys.argv[1:] == ["apply"]
    wanted = json.loads(Path(__file__).with_suffix(".json").read_text())
    app = call("GET", f"/v1/apps?filter[bundleId]={os.environ['BUNDLE_ID']}")["data"][0]["id"]
    groups, _ = pages(f"/v1/apps/{app}/subscriptionGroups?limit=50")
    group = next(g["id"] for g in groups if g["attributes"]["referenceName"] == wanted["group"])
    refused = []

    def attempt(what, *arguments):
        try:
            return what(*arguments)
        except Refused as error:
            refused.append(str(error))
            return None

    def existing():
        return {s["attributes"]["productId"]: s
                for s in pages(f"/v1/subscriptionGroups/{group}/subscriptions?limit=50")[0]}

    def report():
        for product, item in existing().items():
            a, p = item["attributes"], prices(item["id"])
            print(f"{product}: {a['state']}, level {a.get('groupLevel')}, {len(p)} countries, "
                  f"USA {p.get('USA')}, TUR {p.get('TUR')}, DEU {p.get('DEU')}")

    report()
    now = existing()
    # The price list is the same for every subscription: an existing one shows it before creating.
    any_id = next(iter(now.values()))["id"]
    print()
    for spec in wanted["subscriptions"]:
        product, item = spec["productId"], now.get(spec["productId"])
        if apply and not item:
            item = create("subscriptions", {
                "name": spec["name"], "productId": product, "subscriptionPeriod": spec["period"],
                "familySharable": False, "groupLevel": spec["level"]}, {"group": link("subscriptionGroups", group)})
            for locale, texts in spec["localizations"].items():
                attempt(create, "subscriptionLocalizations", {"locale": locale, **texts},
                        {"subscription": link("subscriptions", item["id"])})
            territories = [{"type": "territories", "id": t["id"]} for t in pages("/v1/territories?limit=200")[0]]
            attempt(create, "subscriptionAvailabilities", {"availableInNewTerritories": True}, {
                "subscription": link("subscriptions", item["id"]), "availableTerritories": {"data": territories}})
        target = wanted_prices(item["id"] if item else any_id, spec)
        have = prices(item["id"]) if item else {}
        changes = {t: point for t, (price, point) in target.items() if have.get(t) != price}
        print(f"{product}: {'exists' if product in now else 'new'}, level {spec['level']}, "
              + ", ".join(f"{t} {target[t][0]}" for t in ("USA", "TUR", "DEU")) + f", {len(changes)} prices to set")
        if not apply:
            continue
        before = len(refused)
        for territory, point in changes.items():
            if len(refused) - before > 3:
                break  # refused for a reason that holds for every country
            attempt(create, "subscriptionPrices", {"startDate": None}, {
                "subscription": link("subscriptions", item["id"]), "territory": link("territories", territory),
                "subscriptionPricePoint": link("subscriptionPricePoints", point)})
        if item["attributes"].get("groupLevel") != spec["level"]:
            attempt(call, "PATCH", f"/v1/subscriptions/{item['id']}", {"data": {
                "type": "subscriptions", "id": item["id"], "attributes": {"groupLevel": spec["level"]}}})

        if not has_screenshot(item["id"]):
            attempt(add_screenshot, item["id"], Path(__file__).parents[2] / wanted["reviewScreenshot"])

    if apply:
        print()
        report()
    if refused:
        sys.exit("\nApple refused:\n" + "\n".join(refused))


main()
