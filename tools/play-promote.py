"""Moves a version that's already on Google Play (e.g. Internal testing) to
another track, production by default, without uploading anything again.
Run by the "Native Android promote" workflow. VERSION_CODE names the version."""
import json, os, sys
from google.oauth2 import service_account
from google.auth.transport.requests import AuthorizedSession

PACKAGE = os.environ.get("PACKAGE", "com.dungeon.descent")
TRACK = os.environ.get("TRACK", "production")
CODE = os.environ["VERSION_CODE"]
NOTES = os.environ.get("NOTES", "")
creds = service_account.Credentials.from_service_account_info(
    json.loads(os.environ["PLAY_SERVICE_ACCOUNT_JSON"]), scopes=["https://www.googleapis.com/auth/androidpublisher"])
s = AuthorizedSession(creds)
api = f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"

def ok(r, what):
    if r.status_code >= 400:
        sys.exit(f"{what} -> {r.status_code}: {r.text[:800]}")
    return r.json() if r.content else {}

edit = ok(s.post(f"{api}/edits", timeout=120), "open an edit")["id"]
for t in ok(s.get(f"{api}/edits/{edit}/tracks", timeout=120), "read the tracks").get("tracks", []):
    print(t["track"], [(r.get("versionCodes"), r.get("status")) for r in t.get("releases", [])])
release = {"versionCodes": [CODE], "status": "completed"}
if NOTES:
    release["releaseNotes"] = [{"language": "en-US", "text": NOTES}]
ok(s.put(f"{api}/edits/{edit}/tracks/{TRACK}", json={"track": TRACK, "releases": [release]}, timeout=120), f"put it on {TRACK}")
r = s.post(f"{api}/edits/{edit}:commit", timeout=120)
if r.status_code >= 400 and "changesNotSentForReview" in r.text:
    r = s.post(f"{api}/edits/{edit}:commit", params={"changesNotSentForReview": "false"}, timeout=120)
ok(r, "send it to Google")
print(f"versionCode {CODE} sent to the {TRACK} track; Google reviews it next.")
