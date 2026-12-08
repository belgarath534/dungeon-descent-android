"""Uploads the signed app bundle to Google Play (the production track) with
a Google Play service account (PLAY_SERVICE_ACCOUNT_JSON). Run by the
"Android release (GitHub)" workflow, the stand-in for Codemagic's publishing."""
import json, os, sys
from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PACKAGE = os.environ.get("PACKAGE", "com.dungeon.descent")
TRACK = os.environ.get("TRACK", "production")
AAB = sys.argv[1]
creds = service_account.Credentials.from_service_account_info(
    json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]), scopes=["https://www.googleapis.com/auth/androidpublisher"])
s = AuthorizedSession(creds)
api = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
up = f"https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications/{PACKAGE}"

def ok(r, what):
    if r.status_code >= 400:
        sys.exit(f"{what} -> {r.status_code}: {r.text[:600]}")
    return r.json() if r.content else {}

edit = ok(s.post(f"{api}/edits", timeout=120), "open an edit")["id"]
with open(AAB, "rb") as f:
    b = ok(s.post(f"{up}/edits/{edit}/bundles", params={"uploadType": "media"},
                  headers={"Content-Type": "application/octet-stream"}, data=f.read(),
                  timeout=1800), "upload the bundle")  # the native app is ~370 MB with its music pack
code = b["versionCode"]
print(f"Uploaded versionCode {code}.")
ok(s.put(f"{api}/edits/{edit}/tracks/{TRACK}", json={"track": TRACK, "releases": [
    {"versionCodes": [str(code)], "status": "completed"}]}), f"put it on {TRACK}")
ok(s.post(f"{api}/edits/{edit}:commit"), "send it to Google")
print(f"versionCode {code} sent to the {TRACK} track; Google reviews it next.")
