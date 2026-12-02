#!/usr/bin/env python3
"""Print what App Store Connect knows about the app: uploaded builds and whether Apple processed
them (with the reasons when it refused one), TestFlight state, in-app purchases, subscriptions,
App Store versions and tester groups.

An upload can succeed and the build still never show up in TestFlight: Apple refuses it while
processing and says why only by e-mail. The build uploads list keeps those reasons too.

Read-only. Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 and BUNDLE_ID in the environment, and PyJWT
and cryptography. Writes the report to stdout and, on GitHub Actions, to the job summary.
"""
import json, os, sys, time, urllib.error, urllib.request

import jwt

API = "https://api.appstoreconnect.apple.com"
lines = []


def say(text=""):
    print(text)
    lines.append(text)


def token():
    now = int(time.time())
    return jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 1200,
                       "aud": "appstoreconnect-v1"}, os.environ["ASC_KEY_P8"], algorithm="ES256",
                      headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})


class Refused(Exception):
    pass


def get(path):
    request = urllib.request.Request(API + path, headers={"Authorization": "Bearer " + token()})
    try:
        with urllib.request.urlopen(request) as response:
            return json.loads(response.read() or b"{}")
    except urllib.error.HTTPError as error:
        raise Refused(f"{error.code}: {error.read().decode()[:400]}")


def section(title, body):
    say(f"## {title}")
    try:
        body()
    except Refused as refused:
        say(f"(App Store Connect did not answer this: {refused})")
    say()


def main():
    bundle = os.environ["BUNDLE_ID"]
    apps = get(f"/v1/apps?filter[bundleId]={bundle}")["data"]
    if not apps:
        sys.exit(f"No app with the bundle id {bundle} in App Store Connect.")
    app = apps[0]
    app_id = app["id"]
    say(f"# {app['attributes']['name']} ({bundle}, Apple ID {app_id})")
    say()

    def uploads():
        data = get(f"/v1/apps/{app_id}/buildUploads?limit=20&sort=-uploadedDate")["data"]
        if not data:
            say("No uploads.")
        for upload in data:
            a = upload["attributes"]
            state = a.get("state") or {}
            say(f"- {a.get('cfBundleShortVersionString')} ({a.get('cfBundleVersion')}), "
                f"uploaded {a.get('uploadedDate') or a.get('createdDate')}: {state.get('state')}")
            for kind in ("errors", "warnings"):
                for item in state.get(kind) or []:
                    say(f"    {kind[:-1]}: {item.get('code', '')} {item.get('description') or item.get('message') or item}")

    def builds():
        data = get(f"/v1/builds?filter[app]={app_id}&sort=-uploadedDate&limit=20"
                   "&include=preReleaseVersion,buildBetaDetail")
        included = {(i["type"], i["id"]): i["attributes"] for i in data.get("included", [])}
        if not data["data"]:
            say("No processed builds.")
        for build in data["data"]:
            a = build["attributes"]
            rel = build.get("relationships", {})
            version = included.get(("preReleaseVersions",
                                    (rel.get("preReleaseVersion", {}).get("data") or {}).get("id")), {})
            beta = included.get(("buildBetaDetails",
                                 (rel.get("buildBetaDetail", {}).get("data") or {}).get("id")), {})
            say(f"- {version.get('version', '?')} ({a.get('version')}), uploaded {a.get('uploadedDate')}: "
                f"processing {a.get('processingState')}, TestFlight internal {beta.get('internalBuildState')}, "
                f"external {beta.get('externalBuildState')}{', expired' if a.get('expired') else ''}")

    def purchases():
        groups = get(f"/v1/apps/{app_id}/subscriptionGroups?include=subscriptions&limit=50")
        subs = [i for i in groups.get("included", []) if i["type"] == "subscriptions"]
        if not groups["data"]:
            say("No subscription groups.")
        for group in groups["data"]:
            say(f"- Subscription group {group['attributes'].get('referenceName')}")
        for sub in subs:
            a = sub["attributes"]
            say(f"  - {a.get('productId')} ({a.get('name')}, {a.get('subscriptionPeriod')}): {a.get('state')}")
        items = get(f"/v1/apps/{app_id}/inAppPurchasesV2?limit=50")["data"]
        if not items:
            say("No in-app purchases.")
        for item in items:
            a = item["attributes"]
            say(f"- {a.get('productId')} ({a.get('name')}, {a.get('inAppPurchaseType')}): {a.get('state')}")

    def versions():
        data = get(f"/v1/apps/{app_id}/appStoreVersions?limit=10")["data"]
        if not data:
            say("No App Store versions.")
        for version in data:
            a = version["attributes"]
            say(f"- {a.get('platform')} {a.get('versionString')}: "
                f"{a.get('appVersionState') or a.get('appStoreState')}")

    def groups():
        data = get(f"/v1/apps/{app_id}/betaGroups?limit=50")["data"]
        if not data:
            say("No tester groups.")
        for group in data:
            a = group["attributes"]
            testers = get(f"/v1/betaGroups/{group['id']}/betaTesters?limit=200")["data"]
            kind = "internal" if a.get("isInternalGroup") else "external"
            say(f"- {a.get('name')} ({kind}): {len(testers)} testers")

    section("Uploads (what Apple did with each upload)", uploads)
    section("Builds", builds)
    section("In-app purchases and subscriptions", purchases)
    section("App Store versions", versions)
    section("TestFlight groups", groups)

    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as out:
            out.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
