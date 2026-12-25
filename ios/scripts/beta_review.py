#!/usr/bin/env python3
"""Send one build to TestFlight's Beta App Review and add it to an external group, printing
exactly what App Store Connect answers, so its reasons show when the website only says
"There was an error processing your request".

    beta_review.py VERSION BUILD GROUP "WHAT TO TEST"

First prints the Test Information App Store Connect holds (beta app description, feedback
e-mail, privacy policy, review contact) and the build's state, then adds the build to the group,
sets "What to Test" (en-US) and submits it. Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 and
BUNDLE_ID, and PyJWT and cryptography.
"""
import json, os, sys, time, urllib.error, urllib.request

import jwt

API = "https://api.appstoreconnect.apple.com/v1"


def token():
    now = int(time.time())
    return jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 1200,
                       "aud": "appstoreconnect-v1"}, os.environ["ASC_KEY_P8"], algorithm="ES256",
                      headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})


def call(method, path, body=None, fatal=True):
    request = urllib.request.Request(API + path, method=method,
                                     data=None if body is None else json.dumps(body).encode(),
                                     headers={"Authorization": "Bearer " + token(),
                                              "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request) as response:
            text = response.read()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as error:
        detail = error.read().decode()
        print(f"\n{method} {path} -> {error.code}\n{detail}\n")
        if fatal:
            sys.exit(1)
        return None


def main(version, number, group_name, what_to_test):
    bundle = os.environ["BUNDLE_ID"]
    app = call("GET", f"/apps?filter[bundleId]={bundle}")["data"][0]
    app_id = app["id"]
    print(f"App {app['attributes']['name']} ({app_id})")

    print("\n## Test Information")
    for loc in call("GET", f"/apps/{app_id}/betaAppLocalizations")["data"]:
        a = loc["attributes"]
        print(f"  {a['locale']}: description={bool(a.get('description'))} feedbackEmail={a.get('feedbackEmail')!r} "
              f"privacyPolicyUrl={a.get('privacyPolicyUrl')!r} marketingUrl={a.get('marketingUrl')!r}")
    detail = call("GET", f"/apps/{app_id}/betaAppReviewDetail", fatal=False)
    if detail:
        a = detail["data"]["attributes"]
        print("  review contact: " + ", ".join(f"{k}={'set' if a.get(k) else 'MISSING'}" for k in
              ("contactFirstName", "contactLastName", "contactPhone", "contactEmail")) +
              f", demoAccountRequired={a.get('demoAccountRequired')}")
    licence = call("GET", f"/apps/{app_id}/betaLicenseAgreement", fatal=False)
    if licence:
        print(f"  licence agreement text set: {bool(licence['data']['attributes'].get('agreementText'))}")

    builds = call("GET", f"/builds?filter[app]={app_id}&filter[version]={number}"
                         f"&filter[preReleaseVersion.version]={version}&include=buildBetaDetail")
    if not builds["data"]:
        sys.exit(f"No build {version} ({number}).")
    build = builds["data"][0]
    build_id = build["id"]
    a = build["attributes"]
    print(f"\n## Build {version} ({number}): processing {a.get('processingState')}, expired {a.get('expired')}, "
          f"encryption declared {a.get('usesNonExemptEncryption')}")
    for item in builds.get("included", []):
        if item["type"] == "buildBetaDetails":
            print(f"  internal {item['attributes'].get('internalBuildState')}, external {item['attributes'].get('externalBuildState')}")

    groups = call("GET", f"/apps/{app_id}/betaGroups")["data"]
    group = next((g for g in groups if g["attributes"]["name"] == group_name), None)
    if group is None:
        sys.exit(f"No group named {group_name!r}: " + ", ".join(g["attributes"]["name"] for g in groups))
    print(f"\n## Adding the build to {group_name}")
    call("POST", f"/betaGroups/{group['id']}/relationships/builds",
         {"data": [{"type": "builds", "id": build_id}]}, fatal=False)

    print("## What to Test (en-US)")
    locs = call("GET", f"/builds/{build_id}/betaBuildLocalizations")["data"]
    en = next((l for l in locs if l["attributes"]["locale"] == "en-US"), None)
    if en:
        call("PATCH", f"/betaBuildLocalizations/{en['id']}", {"data": {"type": "betaBuildLocalizations",
             "id": en["id"], "attributes": {"whatsNew": what_to_test}}}, fatal=False)
    else:
        call("POST", "/betaBuildLocalizations", {"data": {"type": "betaBuildLocalizations",
             "attributes": {"locale": "en-US", "whatsNew": what_to_test},
             "relationships": {"build": {"data": {"type": "builds", "id": build_id}}}}}, fatal=False)

    print("## Submitting to Beta App Review")
    answer = call("POST", "/betaAppReviewSubmissions", {"data": {"type": "betaAppReviewSubmissions",
                  "relationships": {"build": {"data": {"type": "builds", "id": build_id}}}}}, fatal=False)
    if answer:
        print(f"Submitted: {answer['data']['attributes'].get('betaReviewState')}")
    else:
        sys.exit("App Store Connect refused the submission; its reason is above.")


if __name__ == "__main__":
    main(*sys.argv[1:5])
