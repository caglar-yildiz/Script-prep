#!/usr/bin/env python3
"""Make or remove the App Store signing files for one CI build, through the App Store Connect API.

    signing.py setup OUT_DIR    a new private key, an Apple Distribution certificate and an
                                App Store profile for the bundle id, written to OUT_DIR

No signing key is kept anywhere: each build makes its own certificate, and first revokes the
certificate and profile an earlier build made (Apple allows only a few distribution
certificates; revoking one does not touch builds already uploaded or on the App Store).
Needs ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_P8 and BUNDLE_ID in the environment, and the
PyJWT and cryptography packages.
"""
import base64, json, os, subprocess, sys, time, urllib.error, urllib.request

import jwt

API = "https://api.appstoreconnect.apple.com/v1"


def token():
    now = int(time.time())
    return jwt.encode({"iss": os.environ["ASC_ISSUER_ID"], "iat": now, "exp": now + 1200,
                       "aud": "appstoreconnect-v1"}, os.environ["ASC_KEY_P8"], algorithm="ES256",
                      headers={"kid": os.environ["ASC_KEY_ID"], "typ": "JWT"})


def call(method, path, body=None):
    request = urllib.request.Request(API + path, method=method,
                                     data=None if body is None else json.dumps(body).encode(),
                                     headers={"Authorization": "Bearer " + token(),
                                              "Content-Type": "application/json"})
    try:
        with urllib.request.urlopen(request) as response:
            text = response.read()
            return json.loads(text) if text else {}
    except urllib.error.HTTPError as error:
        sys.exit(f"{method} {path} answered {error.code}: {error.read().decode()[:1500]}")


PREFIX = "Memo Everything CI "


def forget_earlier_builds():
    profiles = call("GET", "/profiles?limit=200&include=certificates")
    for profile in profiles["data"]:
        if not profile["attributes"]["name"].startswith(PREFIX):
            continue
        certificates = profile.get("relationships", {}).get("certificates", {}).get("data") or []
        call("DELETE", "/profiles/" + profile["id"])
        print("Deleted the earlier build's profile " + profile["attributes"]["name"])
        for certificate in certificates:
            call("DELETE", "/certificates/" + certificate["id"])
            print("Revoked the earlier build's certificate " + certificate["id"])


# Capabilities the app's entitlements use; the profile only carries those the App ID has.
CAPABILITIES = {"APPLE_ID_AUTH": [{"key": "APPLE_ID_AUTH_APP_CONSENT", "options": [{"key": "PRIMARY_APP_CONSENT"}]}]}


def enable_capabilities(bundle_id):
    present = {c["attributes"]["capabilityType"]
               for c in call("GET", f"/bundleIds/{bundle_id}/bundleIdCapabilities?limit=200")["data"]}
    for capability, settings in CAPABILITIES.items():
        if capability in present:
            continue
        call("POST", "/bundleIdCapabilities", {"data": {"type": "bundleIdCapabilities",
            "attributes": {"capabilityType": capability, "settings": settings},
            "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": bundle_id}}}}})
        print(f"Turned on {capability} for the App ID.")


def setup(out):
    os.makedirs(out, exist_ok=True)
    forget_earlier_builds()
    bundle = os.environ["BUNDLE_ID"]
    found = call("GET", "/bundleIds?filter[identifier]=" + bundle + "&limit=50")["data"]
    found = [b for b in found if b["attributes"]["identifier"] == bundle]
    if not found:
        sys.exit(f"The bundle id {bundle} is not registered: add it under Identifiers on developer.apple.com.")
    enable_capabilities(found[0]["id"])
    key, csr = f"{out}/key.pem", f"{out}/request.csr"
    subprocess.run(["/usr/bin/openssl", "req", "-new", "-newkey", "rsa:2048", "-nodes", "-keyout", key,
                    "-out", csr, "-subj", "/CN=Memo Everything CI/C=TR"], check=True, capture_output=True)
    with open(csr) as f:
        certificate = call("POST", "/certificates", {"data": {"type": "certificates", "attributes": {
            "certificateType": "DISTRIBUTION", "csrContent": f.read()}}})["data"]
    with open(f"{out}/certificate.id", "w") as f:
        f.write(certificate["id"])
    with open(f"{out}/certificate.cer", "wb") as f:
        f.write(base64.b64decode(certificate["attributes"]["certificateContent"]))
    name = f"{PREFIX}{int(time.time())}"
    profile = call("POST", "/profiles", {"data": {"type": "profiles",
        "attributes": {"name": name, "profileType": "IOS_APP_STORE"},
        "relationships": {"bundleId": {"data": {"type": "bundleIds", "id": found[0]["id"]}},
                          "certificates": {"data": [{"type": "certificates", "id": certificate["id"]}]}}}})["data"]
    with open(f"{out}/profile.id", "w") as f:
        f.write(profile["id"])
    with open(f"{out}/profile.name", "w") as f:
        f.write(name)
    with open(f"{out}/profile.mobileprovision", "wb") as f:
        f.write(base64.b64decode(profile["attributes"]["profileContent"]))
    print(f"Made certificate {certificate['id']} and profile '{name}'.")


if __name__ == "__main__":
    {"setup": setup}[sys.argv[1]](sys.argv[2])
