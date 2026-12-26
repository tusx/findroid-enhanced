"""Keep the fork's history. Only reviewed main runs here, never the proposed tree."""
import base64
import json
import os
import re
import subprocess
import time
from datetime import datetime, timezone

REPO = "tusx/findroid-enhanced"
UPSTREAM = "jarnedemeulemeester/findroid"
BOT = "github-actions[bot]"
ROOT = "repos/" + REPO
SOURCE = re.compile(r"(?:app/(?:phone|tv)|core|data|player/(?:core|local)|setup|modes/film|settings)"
                    r"/src/(?:main|libre|test|debug)/(?:java|kotlin|res)/[\w+./-]+\.(?:kt|java|xml|png|webp|jpg)")
def require(condition, message="State changed. Review the sync manually."):
    if not condition:
        raise ValueError(message)


def git(*args):
    return subprocess.check_output(["git", *args], text=True).strip()


def api(path, method="GET", **args):
    cmd = ["gh", "api", path, "-X", method]
    if args:
        cmd.extend(["--input", "-"])
    result = subprocess.check_output(cmd, input=json.dumps(args), text=True)
    return json.loads(result) if result.strip() else None


def safe_diff(base, tree):
    # Reject links, submodules, unusual filenames and changes to tests/build controls.
    diff = subprocess.check_output(["git", "diff-tree", "--no-commit-id", "--no-renames",
                                    "--raw", "-r", "-z", base, tree]).split(b"\0")
    require(len(diff) > 1, "No changes to import.")
    for header, raw in zip(diff[::2], diff[1::2]):
        old, new = header[1:].split()[:2]
        path = raw.decode()
        require({old, new} <= {b"000000", b"100644"} and SOURCE.fullmatch(path)
                and "/." not in path and "/src/test/" not in path,
                "Changes outside ordinary app source and resources need owner review.")


def plan(base, upstream):
    if subprocess.run(["git", "merge-base", "--is-ancestor", upstream, base]).returncode == 0:
        return None
    common = git("merge-base", base, upstream)
    safe_diff(common, upstream)
    result = subprocess.run(["git", "merge-tree", "--write-tree", base, upstream],
                            capture_output=True, text=True)
    require(result.returncode == 0, "Merge conflict. Resolve in a reviewed PR.")
    tree = result.stdout.strip()
    require(re.fullmatch("[0-9a-f]{40}", tree))
    safe_diff(base, tree)
    return tree


def protected(base):
    tip = api(ROOT + "/branches/main")
    require(tip["protected"] and tip["commit"]["sha"] == base)
    rules = api(ROOT + "/rules/branches/main")
    prs = [r["parameters"] for r in rules if r["type"] == "pull_request"]
    checks = [r["parameters"] for r in rules if r["type"] == "required_status_checks"]
    require(any(p["require_code_owner_review"] and p["dismiss_stale_reviews_on_push"] for p in prs)
            and any(c["strict_required_status_checks_policy"]
                    and any(k["context"] == "Assemble" and k["integration_id"] == 15368
                            for k in c["required_status_checks"]) for c in checks),
            "Check main protection before syncing.")


def tested(run, branch, sha):
    require(run["path"] == ".github/workflows/build.yaml" and run["event"] == "workflow_dispatch"
            and run["actor"]["login"] == BOT and run["head_repository"]["full_name"] == REPO
            and run["head_sha"] == sha and run["head_branch"] == branch
            and run["conclusion"] == "success" and run["run_attempt"] == 1)
    age = datetime.now(timezone.utc) - datetime.fromisoformat(run["updated_at"].replace("Z", "+00:00"))
    require(0 <= age.total_seconds() <= 1800)


def stage(base, upstream, tree, branch):
    ref = "refs/heads/" + branch
    if git("ls-remote", "origin", ref):
        print("A sync already exists for these revisions. Inspect it before retrying.")
        return
    os.environ.update({f"GIT_{role}_{k}": v for role in ("AUTHOR", "COMMITTER")
                       for k, v in [("NAME", BOT), ("EMAIL", "41898282+github-actions[bot]@users.noreply.github.com")]})
    sha = git("commit-tree", tree, "-p", base, "-p", upstream, "-m", "Sync Findroid " + upstream)
    auth = base64.b64encode(("x-access-token:" + os.environ["GH_TOKEN"]).encode()).decode()
    subprocess.run(["git", "push", "https://github.com/" + REPO + ".git", sha + ":" + ref],
                   env={**os.environ, "GIT_CONFIG_COUNT": "1",
                        "GIT_CONFIG_KEY_0": "http.https://github.com/.extraheader",
                        "GIT_CONFIG_VALUE_0": "AUTHORIZATION: basic " + auth}, check=True)
    api(ROOT + "/actions/workflows/build.yaml/dispatches", "POST", ref=branch)
    print("Sent candidate to the read-only Android build", sha)


def land(base, upstream, tree, branch, run):
    sha = api(ROOT + "/git/ref/heads/" + branch)["object"]["sha"]
    tested(run, branch, sha)
    require(api(ROOT + "/actions/workflows/build.yaml")["id"] == run["workflow_id"])
    jobs = api(ROOT + "/actions/runs/" + str(int(run["id"])) + "/jobs")["jobs"]
    require(len(jobs) == 1 and jobs[0]["name"] == "Assemble" and jobs[0]["conclusion"] == "success"
            and jobs[0]["head_sha"] == sha)
    require(git("show", "-s", "--format=%P %T", sha) == f"{base} {upstream} {tree}")
    title = "Sync upstream Findroid " + upstream[:12]
    pr = api(ROOT + "/pulls", "POST", title=title, head=branch, base="main",
             body=f"Upstream https://github.com/{UPSTREAM}/commit/{upstream}\n\n"
                  f"Tested {sha} in https://github.com/{REPO}/actions/runs/{run['id']}")
    path = ROOT + "/pulls/" + str(int(pr["number"]))
    for _ in range(12):
        pr = api(path)
        require(pr["user"]["login"] == BOT and pr["base"]["sha"] == base
                and pr["base"]["ref"] == "main" and pr["head"]["sha"] == sha
                and pr["head"]["repo"]["full_name"] == REPO and pr["state"] == "open"
                and not pr["draft"])
        if pr["mergeable"] and pr["mergeable_state"] == "clean":
            break
        time.sleep(5)
    else:
        raise ValueError("Review pending checks or required approvals on the PR.")
    protected(base)
    require(api("repos/" + UPSTREAM + "/commits/main")["sha"] == upstream)
    result = api(path + "/merge", "PUT", sha=sha, merge_method="merge")
    require(result["merged"])
    # A token-created merge may have no push-triggered main run. The draft gate
    # requires verification at the final merged SHA, not just the candidate.
    require(api(ROOT + "/commits/main")["sha"] == result["sha"])
    api(ROOT + "/actions/workflows/build.yaml/dispatches", "POST", ref="main")
    print("Merged tested source through PR", pr["number"])


def main():
    env = os.environ
    require(env["GITHUB_REPOSITORY"] == REPO and env["GITHUB_REF"] == "refs/heads/main")
    base = git("rev-parse", "HEAD")
    require(env["GITHUB_SHA"] == base)
    git("fetch", "--no-tags", "https://github.com/" + UPSTREAM + ".git", "refs/heads/main")
    upstream = git("rev-parse", "FETCH_HEAD")
    print("Enhanced", base, "upstream", upstream)
    tree = plan(base, upstream)
    if not tree or env["PREVIEW"] == "true":
        print("Already current." if not tree else "Preview only. Proposed tree " + tree)
        return
    require(env["ENABLED"] == "true", "FINDROID_AUTO_SYNC is paused.")
    protected(base)
    branch = f"sync/findroid-{base[:12]}-{upstream[:12]}"
    if env["GITHUB_EVENT_NAME"] == "workflow_run":
        with open(env["GITHUB_EVENT_PATH"]) as event:
            land(base, upstream, tree, branch, json.load(event)["workflow_run"])
    else:
        stage(base, upstream, tree, branch)


if __name__ == "__main__":
    main()
