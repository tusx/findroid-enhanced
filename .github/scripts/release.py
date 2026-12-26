"""Create an editable Enhanced draft. No signing or store publication."""
import json
import os
import re
import subprocess
from pathlib import Path
from string import Template

ROOT = "repos/tusx/findroid-enhanced"
WEB = "https://github.com/tusx/findroid-enhanced"
FORK = "956574081b37b38776546e73ae322f57a7a577c2"
VERSION = r"(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)\.(?:0|[1-9]\d*)"


def api(endpoint, payload=None):
    cmd = ["gh", "api", ROOT + endpoint]
    if payload is not None:
        cmd += ["-X", "POST", "--input", "-"]
    return json.loads(subprocess.check_output(cmd, text=True, input=json.dumps(payload)))


def previous(tags, version):
    if not re.fullmatch(VERSION, version):
        raise ValueError("Enter a numeric version such as 1.0.0")
    numbers = lambda t: tuple(map(int, t.removeprefix("enhanced-v").split(".")))
    published = [t for t in tags if re.fullmatch("enhanced-v" + VERSION, t)]
    if not published:
        return None
    last = max(published, key=numbers)
    if numbers(version) <= numbers(last):
        raise ValueError("The version must advance beyond " + last)
    return last


def breakdown(entries):
    sections = {}
    for line in entries:
        sha, title = line.split(" ", 1)
        title = re.sub(r"[\x00-\x1f\x60<>\[\]]", " ", title).replace("@", "＠").strip()[:150]
        prefix = title.lower().split(":", 1)[0].split("(", 1)[0]
        section = {"feat": "Features", "fix": "Fixes", "security": "Security", "docs": "Documentation",
                   "build": "Build", "ci": "Automation", "test": "Tests"}.get(prefix, "Other changes")
        if "sync/findroid-" in title or title.startswith("Sync upstream Findroid "):
            section = "Upstream"
        sections.setdefault(section, []).append(f"- {title} ([{sha[:8]}]({WEB}/commit/{sha}))")
    return "\n\n".join("### " + key + "\n\n" + "\n".join(rows) for key, rows in sections.items())


def create():
    sha = os.environ["GITHUB_SHA"]
    version = os.environ["VERSION"]
    summary, testing = (os.environ[key].strip() for key in ("SUMMARY", "TESTING"))
    if not summary or not testing or api("/commits/main")["sha"] != sha:
        raise ValueError("Check the summary, device tests and main revision.")
    tag = "enhanced-v" + version
    releases = subprocess.check_output(["gh", "api", "--paginate", ROOT + "/releases?per_page=100",
                                        "--jq", ".[]|[.tag_name,.draft]|@tsv"], text=True)
    tags = dict(line.split("\t") for line in releases.splitlines())
    last = previous([t for t in tags if tags[t] == "false"], version)
    if tag in tags or subprocess.check_output(["git", "tag", "--list", tag]).strip():
        raise ValueError("Existing tag or draft preserved")
    runs = api("/actions/workflows/build.yaml/runs?branch=main&head_sha=" + sha)["workflow_runs"]
    if not runs or runs[0]["head_sha"] != sha or runs[0]["conclusion"] != "success":
        raise ValueError("Wait for a successful main build")
    start = "refs/tags/" + last if last else FORK
    subprocess.run(["git", "merge-base", "--is-ancestor", start, sha], check=True)
    commits = subprocess.check_output(["git", "log", "--first-parent", "--format=%H %s", "-40",
                                       f"{start}..{sha}"], text=True).splitlines()
    if not commits:
        raise ValueError("No changes since previous release")
    comparison = f"[Full comparison with {last or 'the original fork point'}]({WEB}/compare/{last or FORK}...{sha})"
    body = Template(Path(".github/release-template.md").read_text()).substitute(
        version=version, summary=summary, changes=breakdown(commits), run=runs[0]["html_url"],
        compare=comparison, revision=f"{WEB}/commit/{sha}", testing=testing,
        limitations=os.environ.get("LIMITATIONS", "").strip())
    result = api("/releases", dict(tag_name=tag, name="Findroid Enhanced " + version,
                                    target_commitish=sha, draft=True, prerelease=True, body=body))
    print(result["html_url"])


if __name__ == "__main__":
    create()
