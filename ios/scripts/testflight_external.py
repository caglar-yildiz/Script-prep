#!/usr/bin/env python3
"""Put a build in an external TestFlight group and send it to Beta App Review.

App Store Connect's web page often answers "There was an error processing your request" without
saying why; the API names the reason, so each step prints Apple's own answer. Before submitting,
it fills in what Beta App Review needs and is still missing: the privacy policy URL of the Test
Information and the build's "What to Test". It does nothing twice: a build already in the group
or already submitted is left as it is.

Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8, BUNDLE_ID, GROUP (the external group's name), BUILD
(the build number) and PRIVACY_URL in the environment, and PyJWT and cryptography. Prints no
e-mail addresses or links: the log is public on a public repository.
"""
import json, os, sys, time, urllib.error, urllib.request

import jwt

API = "https://api.appstoreconnect.apple.com"
WHAT_TO_TEST = (
    "Please try:\n"
    "1. Open the sample scene, pick a role and start rehearsing; switch to another app in the "
    "middle, the rehearsal should keep playing.\n"
    "2. Settings > Premium: buy the monthly plan (free in TestFlight).\n"
    "3. In a script of your own, tap Prepare studio voices.\n"
    "4. Ensemble rehearsal: sign in with Apple.\n"
    "5. Settings > Delete account.\n"
    "Send a screenshot of anything that goes wrong.")


def token():
    now = int(time.time())
    return jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 1200,
                       "aud": "appstoreconnect-v1"}, os.environ["ASC_KEY_P8"], algorithm="ES256",
                      headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})


class Refused(Exception):
    pass


def call(method, path, body=None):
    data = json.dumps(body).encode() if body is not None else None
    request = urllib.request.Request(API + path, data=data, method=method, headers={
        "Authorization": "Bearer " + token(), "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request) as response:
            text = response.read()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as error:
        raise Refused(apple_reasons(error.code, error.read().decode()))


def apple_reasons(code, text):
    try:
        errors = json.loads(text).get("errors") or []
    except ValueError:
        return f"{code}: {text[:500]}"
    return f"{code}: " + "; ".join(
        f"{e.get('code')} - {e.get('title')}: {e.get('detail')}" for e in errors)


def step(title, action):
    print(f"\n## {title}")
    try:
        action()
        return True
    except Refused as refused:
        print(f"Apple refused: {refused}")
        return False


def main():
    group_name, number = os.environ["GROUP"], os.environ["BUILD"]
    app = call("GET", f"/v1/apps?filter[bundleId]={os.environ['BUNDLE_ID']}")["data"][0]
    app_id = app["id"]
    builds = call("GET", f"/v1/builds?filter[app]={app_id}&filter[version]={number}&limit=5")["data"]
    if not builds:
        sys.exit(f"No build {number}.")
    build = builds[0]
    print(f"Build {number}: processing {build['attributes'].get('processingState')}")
    groups = [g for g in call("GET", f"/v1/apps/{app_id}/betaGroups?limit=50")["data"]
              if g["attributes"].get("name") == group_name]
    if not groups or groups[0]["attributes"].get("isInternalGroup"):
        sys.exit(f"No external group called {group_name}.")
    group = groups[0]

    def privacy():
        localizations = call("GET", f"/v1/apps/{app_id}/betaAppLocalizations?limit=50")["data"]
        if not localizations:
            print("No Test Information yet: adding English (U.S.) with the privacy policy URL.")
            call("POST", "/v1/betaAppLocalizations", {"data": {
                "type": "betaAppLocalizations",
                "attributes": {"locale": "en-US", "privacyPolicyUrl": os.environ["PRIVACY_URL"]},
                "relationships": {"app": {"data": {"type": "apps", "id": app_id}}}}})
            return
        for localization in localizations:
            a = localization["attributes"]
            if a.get("privacyPolicyUrl"):
                print(f"{a.get('locale')}: privacy policy URL already set.")
                continue
            call("PATCH", f"/v1/betaAppLocalizations/{localization['id']}", {"data": {
                "type": "betaAppLocalizations", "id": localization["id"],
                "attributes": {"privacyPolicyUrl": os.environ["PRIVACY_URL"]}}})
            print(f"{a.get('locale')}: privacy policy URL added.")

    def what_to_test():
        existing = call("GET", f"/v1/builds/{build['id']}/betaBuildLocalizations?limit=50")["data"]
        if any(l["attributes"].get("whatsNew") for l in existing):
            print("What to Test already written.")
            return
        english = [l for l in existing if l["attributes"].get("locale") == "en-US"]
        if english:
            call("PATCH", f"/v1/betaBuildLocalizations/{english[0]['id']}", {"data": {
                "type": "betaBuildLocalizations", "id": english[0]["id"],
                "attributes": {"whatsNew": WHAT_TO_TEST}}})
        else:
            call("POST", "/v1/betaBuildLocalizations", {"data": {
                "type": "betaBuildLocalizations",
                "attributes": {"locale": "en-US", "whatsNew": WHAT_TO_TEST},
                "relationships": {"build": {"data": {"type": "builds", "id": build["id"]}}}}})
        print("What to Test written.")

    def add_to_group():
        inside = call("GET", f"/v1/betaGroups/{group['id']}/builds?limit=50")["data"]
        if any(b["id"] == build["id"] for b in inside):
            print(f"Build {number} is already in {group_name}.")
            return
        call("POST", f"/v1/betaGroups/{group['id']}/relationships/builds",
             {"data": [{"type": "builds", "id": build["id"]}]})
        print(f"Build {number} added to {group_name}.")

    def submit():
        earlier = call("GET", f"/v1/betaAppReviewSubmissions?filter[build]={build['id']}")["data"]
        if earlier:
            for s in earlier:
                print(f"Already submitted: {s['attributes'].get('betaReviewState')} "
                      f"({s['attributes'].get('submittedDate')}); not sending it again.")
            return
        answer = call("POST", "/v1/betaAppReviewSubmissions", {"data": {
            "type": "betaAppReviewSubmissions",
            "relationships": {"build": {"data": {"type": "builds", "id": build["id"]}}}}})
        print(f"Sent to Beta App Review: {answer['data']['attributes'].get('betaReviewState')}")

    done = [step("Test Information: privacy policy URL", privacy),
            step("What to Test", what_to_test),
            step(f"Add build {number} to {group_name}", add_to_group)]
    if all(done):
        done.append(step("Beta App Review", submit))
    else:
        print("\nNot submitting: an earlier step was refused.")
    if not all(done):
        sys.exit(1)


if __name__ == "__main__":
    main()
