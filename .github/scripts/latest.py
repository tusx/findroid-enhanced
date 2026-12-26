"""Only promote full, versioned Enhanced releases. Never run a downloaded artifact."""
import hashlib
import json
import os
import re
import subprocess
import time

ROOT = "repos/tusx/findroid-enhanced"
TAG = re.compile(r"enhanced-v((?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*))")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def api(path, **data):
    command = ["gh", "api", ROOT + path]
    if data:
        command += ["--method", "PATCH", "--input", "-"]
    response = subprocess.run(command, input=json.dumps(data), text=True, capture_output=True)
    if response.returncode and path == "/releases/latest" and "HTTP 404" in response.stderr:
        return None
    response.check_returncode()
    return json.loads(response.stdout)


def releases():
    result = subprocess.check_output(
        ["gh", "api", "--paginate", "--slurp", ROOT + "/releases?per_page=100"], text=True)
    return [r for page in json.loads(result) for r in page]


def version(item):
    return tuple(map(int, TAG.fullmatch(item["tag_name"])[1].split(".")))


def newest(rows):
    return max((item for item in rows if not item["draft"] and not item["prerelease"]
                and TAG.fullmatch(item["tag_name"])), key=version, default=None)


def approved_assets(assets, manifest, digest):
    require(hashlib.sha256(manifest).hexdigest() == digest, "Check SHA256SUMS against the approved copy")
    expected = {"SHA256SUMS": "sha256:" + digest}
    for line in manifest.decode("utf-8").splitlines():
        m = re.fullmatch(r"([0-9a-f]{64}) [ *]([a-zA-Z0-9][a-zA-Z0-9._+-]*\.apk)", line)
        require(m and "debug" not in m[2].lower() and m[2] not in expected, "Unexpected APK entry")
        expected[m[2]] = "sha256:" + m[1]
    require(len(expected) > 1 and len(assets) == len(expected), "Attach only the signed APKs and SHA256SUMS")
    require(all(a["state"] == "uploaded" and a["size"] > 0 for a in assets), "Incomplete asset")
    require({a["name"]: a["digest"] for a in assets} == expected, "Release files changed")


def publish(rows, number, digest):
    env = os.environ
    require(env["GITHUB_EVENT_NAME"] == "workflow_dispatch" and env["GITHUB_REF"] == "refs/heads/main"
            and env["GITHUB_ACTOR"] == env["GITHUB_TRIGGERING_ACTOR"] == "tusx",
            "Only the owner can finalize a draft")
    tag = "enhanced-v" + number
    require(TAG.fullmatch(tag) and re.fullmatch("[0-9a-f]{64}", digest), "Enter a version and checksum")
    candidates = [r for r in rows if r["tag_name"] == tag]
    require(len(candidates) == 1 and candidates[0]["draft"], "Select a unique unpublished draft")
    draft = candidates[0]
    last = newest(rows)
    require(not last or version(draft) > version(last), "Keep the newer release")
    sha = env["GITHUB_SHA"]
    require(draft["target_commitish"] == sha and (draft["body"] or "").strip(), "Review the current main draft")
    require(not subprocess.check_output(["git", "tag", "--list", tag]).strip(), "Tag already exists")
    runs = api("/actions/workflows/build.yaml/runs?branch=main&head_sha=" + sha)["workflow_runs"]
    require(runs and runs[0]["head_sha"] == sha and runs[0]["conclusion"] == "success", "Confirm the main build")
    checks = [a for a in draft["assets"] if a["name"] == "SHA256SUMS"]
    require(len(checks) == 1 and 0 < checks[0]["size"] <= 65536, "Missing or oversized SHA256SUMS")
    content = subprocess.check_output(["gh", "api", ROOT + "/releases/assets/" + str(int(checks[0]["id"])),
                                       "-H", "Accept: application/octet-stream"])
    approved_assets(draft["assets"], content, digest)
    path = "/releases/" + str(int(draft["id"]))
    current_last = newest(releases())
    require(api("/commits/main")["sha"] == sha and
            (current_last or {}).get("id") == (last or {}).get("id"), "Main or release history changed")
    current = api(path)
    require(all(current[k] == draft[k] for k in ("draft", "tag_name", "target_commitish", "body", "assets")),
            "Draft changed. Review again.")
    return api(path, draft=False, prerelease=False, make_latest="true")


def reconcile():
    rows = releases()
    number, digest = os.environ.get("VERSION", ""), os.environ.get("CHECKSUMS", "")
    if number or digest:
        target = publish(rows, number, digest)
    else:
        target = newest(rows)
        if target is None:
            print("No full Enhanced release. Preserving drafts, previews and upstream tags.")
            return
        current = api("/releases/latest")
        if not current or current["id"] != target["id"]:
            require(not current or TAG.fullmatch(current["tag_name"]), "Review the unrelated current Latest release")
            require(not current or version(target) > version(current), "Newer publication detected")
            path = "/releases/" + str(int(target["id"]))
            item = api(path)
            require(not item["draft"] and not item["prerelease"] and item["tag_name"] == target["tag_name"]
                    and newest(releases())["id"] == item["id"], "Release state changed")
            api(path, make_latest="true")
    for delay in (0, 2, 5, 10):
        time.sleep(delay)
        current = api("/releases/latest")
        if current and current["id"] == target["id"] and not current["draft"] and not current["prerelease"]:
            print("Verified Latest", current["tag_name"], current["html_url"])
            return
    raise ValueError("Check the Releases page and run reconciliation without publication inputs")


if __name__ == "__main__":
    reconcile()
