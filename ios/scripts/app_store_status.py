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


def check(label, answer):
    """One line of a checklist; a part App Store Connect will not show is reported, not fatal."""
    try:
        say(f"    {label}: {answer()}")
    except Refused as refused:
        say(f"    {label}: (could not read: {refused})")


def optional(path):
    """The object at path, or None when there is none (some relationships answer 404 then)."""
    try:
        return get(path).get("data")
    except Refused as refused:
        if str(refused).startswith("404"):
            return None
        raise


def count(path):
    answer = get(path)
    return answer.get("meta", {}).get("paging", {}).get("total") or len(answer.get("data") or [])


def names(localizations):
    if not localizations:
        return "MISSING (add a language with a display name and description)"
    parts = []
    for localization in localizations:
        a = localization["attributes"]
        text = f"{a.get('locale')} \"{a.get('name') or ''}\""
        if "description" in a and not a.get("description"):
            text += " without a description"
        if a.get("state"):
            text += f" ({a['state']})"
        parts.append(text)
    return ", ".join(parts)


def screenshot(path):
    shot = optional(path)
    if not shot:
        return "MISSING (a screenshot of the purchase screen, for the reviewer)"
    a = shot["attributes"]
    return f"{a.get('fileName')} ({(a.get('assetDeliveryState') or {}).get('state')})"


def territories(path, availabilities):
    availability = optional(path)
    if not availability:
        return "MISSING (choose the countries in Availability)"
    total = count(f"{availabilities}/{availability['id']}/availableTerritories?limit=200")
    return f"{total} countries" if total else "MISSING (no countries chosen)"


def product_parts(base, localizations, prices, availability, availabilities):
    """What Apple wants before a product leaves MISSING_METADATA."""
    check("display name and description", lambda: names(get(f"{base}/{localizations}?limit=50")["data"]))
    check("price", lambda: "set" if prices() else "MISSING")
    check("review screenshot", lambda: screenshot(f"{base}/appStoreReviewScreenshot"))
    check("countries", lambda: territories(f"{base}/{availability}", availabilities))


def iap_prices(item_id):
    schedule = optional(f"/v2/inAppPurchases/{item_id}/iapPriceSchedule")
    return schedule and count(f"/v1/inAppPurchasePriceSchedules/{schedule['id']}/manualPrices?limit=1")


def filled(attributes, keys):
    missing = [key for key in keys if not attributes.get(key)]
    return "MISSING " + ", ".join(missing) if missing else "set"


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
            check("group display names", lambda: names(
                get(f"/v1/subscriptionGroups/{group['id']}/subscriptionGroupLocalizations?limit=50")["data"]))
        for sub in subs:
            a = sub["attributes"]
            say(f"  - {a.get('productId')} ({a.get('name')}, {a.get('subscriptionPeriod')}): {a.get('state')}")
            if a.get("state") != "APPROVED":
                product_parts(f"/v1/subscriptions/{sub['id']}", "subscriptionLocalizations",
                              lambda s=sub: count(f"/v1/subscriptions/{s['id']}/prices?limit=1"),
                              "subscriptionAvailability", "/v1/subscriptionAvailabilities")
        items = get(f"/v1/apps/{app_id}/inAppPurchasesV2?limit=50")["data"]
        if not items:
            say("No in-app purchases.")
        for item in items:
            a = item["attributes"]
            say(f"- {a.get('productId')} ({a.get('name')}, {a.get('inAppPurchaseType')}): {a.get('state')}")
            if a.get("state") != "APPROVED":
                product_parts(f"/v2/inAppPurchases/{item['id']}", "inAppPurchaseLocalizations",
                              lambda i=item: iap_prices(i["id"]),
                              "inAppPurchaseAvailability", "/v1/inAppPurchaseAvailabilities")

    def versions():
        data = get(f"/v1/apps/{app_id}/appStoreVersions?limit=10")["data"]
        if not data:
            say("No App Store versions.")
        for version in data:
            a = version["attributes"]
            say(f"- {a.get('platform')} {a.get('versionString')}: "
                f"{a.get('appVersionState') or a.get('appStoreState')}")

    def submission():
        versions = [v for v in get(f"/v1/apps/{app_id}/appStoreVersions?filter[platform]=IOS&limit=10")["data"]
                    if v["attributes"].get("appVersionState") not in ("READY_FOR_DISTRIBUTION", "REPLACED_WITH_NEW_VERSION")]
        if not versions:
            say("No iOS version waiting to be submitted.")
            return
        version = versions[0]
        version_id = version["id"]
        say(f"iOS {version['attributes'].get('versionString')} ({version['attributes'].get('appVersionState')}):")

        def build():
            chosen = optional(f"/v1/appStoreVersions/{version_id}/build")
            return f"build {chosen['attributes'].get('version')}" if chosen else "MISSING (choose a build)"
        check("build", build)

        localizations = get(f"/v1/appStoreVersions/{version_id}/appStoreVersionLocalizations?limit=50")["data"]
        if not localizations:
            say("    store texts: MISSING")
        for localization in localizations:
            a = localization["attributes"]
            check(f"{a.get('locale')} texts", lambda a=a: filled(a, ("description", "keywords", "supportUrl")))

            def shots(localization_id=localization["id"]):
                sets = get(f"/v1/appStoreVersionLocalizations/{localization_id}/appScreenshotSets?limit=50")["data"]
                found = []
                for shot_set in sets:
                    shots_in_set = count(f"/v1/appScreenshotSets/{shot_set['id']}/appScreenshots?limit=50")
                    found.append(f"{shot_set['attributes'].get('screenshotDisplayType')} x{shots_in_set}")
                return ", ".join(found) if found else "MISSING"
            check(f"{a.get('locale')} screenshots", shots)

        def review():
            detail = optional(f"/v1/appStoreVersions/{version_id}/appStoreReviewDetail")
            if not detail:
                return "MISSING (contact for App Review)"
            # Only whether each is there: the report is public on a public repository.
            return filled(detail["attributes"], ("contactFirstName", "contactLastName", "contactPhone", "contactEmail"))
        check("App Review contact", review)

        infos = [i for i in get(f"/v1/apps/{app_id}/appInfos")["data"]
                 if i["attributes"].get("appStoreState") != "READY_FOR_SALE"] or get(f"/v1/apps/{app_id}/appInfos")["data"]
        info_id = infos[0]["id"]
        for localization in get(f"/v1/appInfos/{info_id}/appInfoLocalizations?limit=50")["data"]:
            a = localization["attributes"]
            check(f"{a.get('locale')} name and privacy policy", lambda a=a: filled(a, ("name", "privacyPolicyUrl")))
        check("primary category", lambda: "set" if optional(f"/v1/appInfos/{info_id}/primaryCategory") else "MISSING")

        def age():
            declaration = optional(f"/v1/appInfos/{info_id}/ageRatingDeclaration")
            if not declaration:
                return "MISSING"
            a = declaration["attributes"]
            core = ("violenceCartoonOrFantasy", "violenceRealistic", "profanityOrCrudeHumor",
                    "sexualContentOrNudity", "horrorOrFearThemes", "matureOrSuggestiveThemes",
                    "alcoholTobaccoOrDrugUseOrReferences", "medicalOrTreatmentInformation", "gamblingSimulated")
            unanswered = [key for key in core if key in a and a[key] is None]
            return f"MISSING answers ({len(unanswered)})" if unanswered else "answered"
        check("age rating", age)
        check("app price", lambda: "set" if count(f"/v1/appPriceSchedules/{app_id}/manualPrices?limit=1") else "MISSING")
        say("    (App Privacy answers and the purchases added to this version are not in the API: check them by hand.)")

    def groups():
        # No e-mail addresses or links: the report is public on a public repository.
        data = get(f"/v1/apps/{app_id}/betaGroups?limit=50")["data"]
        if not data:
            say("No tester groups.")
        for group in data:
            a = group["attributes"]
            testers = get(f"/v1/betaGroups/{group['id']}/betaTesters?limit=200")["data"]
            kind = "internal" if a.get("isInternalGroup") else "external"
            states = {}
            for tester in testers:
                state = tester["attributes"].get("state") or "?"
                states[state] = states.get(state, 0) + 1
            by_state = ", ".join(f"{count} {state}" for state, count in sorted(states.items())) or "none"
            say(f"- {a.get('name')} ({kind}): {len(testers)} testers ({by_state})")
            builds_in = [b["attributes"].get("version") for b in
                         get(f"/v1/betaGroups/{group['id']}/builds?limit=50")["data"]]
            say(f"    builds: {', '.join(builds_in) or 'none'}")
            if not a.get("isInternalGroup"):
                say(f"    public link: {'on' if a.get('publicLinkEnabled') else 'off'}"
                    f"{', limit ' + str(a.get('publicLinkLimit')) if a.get('publicLinkLimitEnabled') else ''}")

    def beta_review():
        """What Beta App Review needs before an external group can test, and where each build stands."""
        localizations = get(f"/v1/apps/{app_id}/betaAppLocalizations?limit=50")["data"]
        if not localizations:
            say("- Test Information: MISSING (no beta app description or feedback e-mail)")
        for localization in localizations:
            a = localization["attributes"]
            say(f"- Test Information {a.get('locale')}: "
                f"{filled(a, ('description', 'feedbackEmail', 'privacyPolicyUrl'))}")
        detail = optional(f"/v1/apps/{app_id}/betaAppReviewDetail")
        if not detail:
            say("- Beta App Review contact: MISSING")
        else:
            a = detail["attributes"]
            say(f"- Beta App Review contact: "
                f"{filled(a, ('contactFirstName', 'contactLastName', 'contactPhone', 'contactEmail'))}"
                f", sign-in required: {'yes' if a.get('demoAccountRequired') else 'no'}")
        builds = get(f"/v1/builds?filter[app]={app_id}&filter[processingState]=VALID&limit=5"
                     "&include=buildBetaDetail")
        details = {i["id"]: i["attributes"] for i in builds.get("included", [])
                   if i["type"] == "buildBetaDetails"}
        for build in builds["data"]:
            version = build["attributes"].get("version")
            beta = details.get((build["relationships"].get("buildBetaDetail", {}).get("data") or {}).get("id"), {})
            submissions = get(f"/v1/betaAppReviewSubmissions?filter[build]={build['id']}")["data"]
            review = ", ".join(f"{s['attributes'].get('betaReviewState')} "
                               f"(submitted {s['attributes'].get('submittedDate')})" for s in submissions)
            say(f"- Build {version}: external {beta.get('externalBuildState')}, "
                f"Beta App Review: {review or 'not submitted'}, "
                f"encryption answered: {build['attributes'].get('usesNonExemptEncryption') is not None}")

    section("Uploads (what Apple did with each upload)", uploads)
    section("Builds", builds)
    section("In-app purchases and subscriptions", purchases)
    section("App Store versions", versions)
    section("What the iOS version still needs before it can be submitted", submission)
    section("TestFlight groups", groups)
    section("TestFlight external testing (Beta App Review)", beta_review)

    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as out:
            out.write("\n".join(lines) + "\n")


if __name__ == "__main__":
    main()
