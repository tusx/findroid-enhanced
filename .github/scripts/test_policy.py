import contextlib
import os
import runpy
import subprocess
import tempfile
import unittest
from datetime import datetime, timezone
from pathlib import Path
from unittest.mock import patch

sync = runpy.run_path(".github/scripts/upstream.py")
release = runpy.run_path(".github/scripts/release.py")
git = sync["git"]


class Policy(unittest.TestCase):
    def test_merge(self):
        with tempfile.TemporaryDirectory() as root, contextlib.chdir(root):
            git("init", "-q")
            git("config", "user.name", "Test")
            git("config", "user.email", "test@example.invalid")
            git("config", "commit.gpgsign", "false")

            def commit(name, value="initial"):
                file = Path(name)
                file.parent.mkdir(exist_ok=True, parents=True)
                file.write_text(value)
                git("add", ".")
                git("commit", "-qm", "fixture")
                return git("rev-parse", "HEAD")

            source = "core/src/main/java/ui/Fixture.kt"
            ancestor = commit(source)
            fork = commit("fork.txt")
            git("checkout", "-q", "--detach", ancestor)
            upstream = commit(source, "new")
            self.assertIsNone(sync["plan"](fork, ancestor))
            tree = sync["plan"](fork, upstream)
            self.assertEqual(git("show", tree + ":fork.txt"), "initial")
            self.assertEqual(git("show", tree + ":" + source), "new")
            for bad in [".github/workflows/run.yml", "gradlew", "core/src/main/AndroidManifest.xml",
                        "app/phone/build.gradle.kts", "core/src/test/java/Test.kt", "foo/.gitmodules"]:
                git("checkout", "-q", "--detach", ancestor)
                with self.assertRaises(ValueError):
                    sync["plan"](fork, commit(bad))
            git("checkout", "-q", "--detach", ancestor)
            os.symlink("fork.txt", "core/src/main/java/example.kt")
            with self.assertRaises(ValueError):
                sync["plan"](fork, commit(source, "other"))
            git("checkout", "-q", "--detach", ancestor)
            with self.assertRaises(ValueError):
                sync["plan"](commit(source, "conflict"), upstream)

    def test_validation(self):
        event = dict(path=".github/workflows/build.yaml", event="workflow_dispatch",
                     actor={"login":sync["BOT"]}, head_repository={"full_name":sync["REPO"]},
                     head_sha="sha", head_branch="branch", conclusion="success", run_attempt=1,
                     updated_at=datetime.now(timezone.utc).isoformat())
        sync["tested"](event, "branch", "sha")
        for k, v in dict(head_sha="moved", actor={"login":"other"}, run_attempt=2, conclusion="failed",
                         head_branch="main", event="push", updated_at="2024-01-01T00:00:00Z").items():
            with self.assertRaises(ValueError):
                sync["tested"]({**event, k:v}, "branch", "sha")

    def test_rules(self):
        fn = sync["protected"]
        rules = [{"type":"pull_request","parameters":{"require_code_owner_review":True,
                 "dismiss_stale_reviews_on_push":True}},
                 {"type":"required_status_checks","parameters":{"strict_required_status_checks_policy":True,
                  "required_status_checks":[{"context":"Assemble","integration_id":15368}]}}]
        for chosen in (rules, rules[1:], rules[:1]):
            with patch.dict(fn.__globals__, api=lambda p: chosen if "rules/" in p else
                            {"protected":True,"commit":{"sha":"abc"}}):
                if chosen == rules:
                    fn("abc")
                else:
                    with self.assertRaises(ValueError):
                        fn("abc")

    def test_release(self):
        self.assertIsNone(release["previous"](["v1.2.1"], "1.0.0"))
        self.assertEqual(release["previous"](["enhanced-v1.2.3","enhanced-v1.10.2"], "2.0.0"), "enhanced-v1.10.2")
        for invalid in ("v1.2", "01.1.0", "1.2.3", "1.1.1"):
            with self.assertRaises(ValueError):
                release["previous"](["enhanced-v1.2.3"], invalid)
        sha = git("rev-parse", "HEAD")
        fn = release["create"]
        drafts = []

        def api(url, body=None):
            if body:
                drafts.append(body)
                return {"html_url":"test draft"}
            if "runs?" in url:
                return {"workflow_runs":[dict(conclusion="success", head_sha=sha, html_url="test")]}
            return {"sha":sha}

        original = subprocess.check_output
        def fake(cmd, **kw):
            return "" if cmd[0]=="gh" else original(cmd, **kw)
        with patch.dict(fn.__globals__, api=api), patch.dict(os.environ, VERSION="1.0.0",
                SUMMARY="Fixture", TESTING="Test results", GITHUB_SHA=sha), patch.object(
                subprocess, "check_output", side_effect=fake):
            fn()
        self.assertTrue(drafts[0]["draft"] and drafts[0]["prerelease"])
        self.assertEqual(drafts[0]["tag_name"], "enhanced-v1.0.0")
        self.assertIn("Fixture", drafts[0]["body"])
        self.assertIn("Test results", drafts[0]["body"])


if __name__ == "__main__":
    unittest.main()
