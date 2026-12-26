"""Exercise automatic Latest selection and owner confirmation without GitHub writes."""
import hashlib
import os
import runpy
import unittest
from unittest.mock import patch

policy = runpy.run_path(".github/scripts/latest.py")
latest = policy["reconcile"]
sha = "1" * 40


def row(n, **changes):
    return dict({"id": n, "tag_name": f"enhanced-v1.{n}.0", "html_url": "test",
                 "draft": False, "prerelease": False, "body": "Checks", "target_commitish": sha}, **changes)


class Latest(unittest.TestCase):
    def run_policy(self, rows, current=None, publish=False):
        self.writes = []
        def api(path, **data):
            nonlocal current
            if path == "/releases/latest":
                return current
            if path == "/commits/main":
                return {"sha": sha}
            if "/runs?" in path:
                return {"workflow_runs": [{"head_sha": sha, "conclusion": "success"}]}
            item = next(r for r in rows if path == "/releases/" + str(r["id"]))
            if data:
                self.writes.append(data)
                current = {**item, **data}
            return item
        env = dict(GITHUB_ACTOR="tusx", GITHUB_TRIGGERING_ACTOR="tusx", GITHUB_SHA=sha,
                   GITHUB_REF="refs/heads/main", GITHUB_EVENT_NAME="workflow_dispatch",
                   VERSION="1.10.0" if publish else "", CHECKSUMS=self.digest if publish else "")
        with patch.dict(os.environ, env), patch.dict(latest.__globals__, api=api, releases=lambda: rows), \
                patch("subprocess.check_output", side_effect=[b"", self.manifest]):
            latest()

    def setUp(self):
        self.manifest = ("a" * 64 + "  enhanced.apk\n").encode()
        self.digest = hashlib.sha256(self.manifest).hexdigest()
        self.assets = [dict(name=name, state="uploaded", id=i, size=100, digest="sha256:" + h)
                       for i, (name, h) in enumerate([("SHA256SUMS", self.digest), ("enhanced.apk", "a"*64)])]

    def test_published(self):
        rows = [row(2), row(11, draft=True), row(12, prerelease=True), row(10), row(13, tag_name="v3.0.0")]
        self.run_policy(rows, row(2))
        self.assertEqual(self.writes, [{"make_latest": "true"}])
        self.run_policy(rows, row(10))
        self.assertFalse(self.writes)
        self.run_policy([row(10)])
        self.assertEqual(self.writes, [{"make_latest": "true"}])
        self.run_policy([row(2, draft=True), row(12, prerelease=True)])
        self.assertFalse(self.writes)

    def test_publish(self):
        draft = row(10, draft=True, prerelease=True, assets=self.assets)
        self.run_policy([draft], publish=True)
        self.assertEqual(self.writes, [dict(draft=False, prerelease=False, make_latest="true")])
        for rows in [[draft,row(12)], [row(10)], [{**draft,"target_commitish":"other"}]]:
            with self.assertRaises(ValueError):
                self.run_policy(rows, publish=True)
            self.assertFalse(self.writes)

    def test_refuse_tampering(self):
        for assets, content in [(self.assets, self.manifest+b"extra"), (self.assets[:1], self.manifest),
                                (self.assets+[self.assets[0]], self.manifest),
                                ([self.assets[0], {**self.assets[1], "digest":"wrong"}], self.manifest)]:
            with self.assertRaises(ValueError):
                policy["approved_assets"](assets, content, self.digest)


if __name__ == "__main__":
    unittest.main()
