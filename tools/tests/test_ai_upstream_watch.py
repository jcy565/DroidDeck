import os
from pathlib import Path
import subprocess
import tempfile
import textwrap
import unittest


class UpstreamCandidateTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.path = Path(temp.name)
        self.repo = self.path / "work"
        self.repo.mkdir()
        self.origin = self.path / "origin"
        self.official = self.path / "official"
        self.git("init", "-q", "--bare", str(self.origin))
        self.git("init", "-q", "--bare", str(self.official))
        self.git("init", "-q", "-b", "main")
        self.git("config", "user.name", "Fixture")
        self.git("config", "user.email", "fixture@example.invalid")
        self.git("config", "url." + str(self.official) + ".insteadOf", "https://github.com/Droid-Deck/DroidDeck.git")
        self.commit("shared", "initial")
        self.git("push", str(self.official), "main")
        self.git("checkout", "-qb", "ai-simple-rebuild")
        self.commit("shared", "local")
        self.git("remote", "add", "origin", str(self.origin))
        self.git("push", "origin", "ai-simple-rebuild")
        source = Path(__file__).resolve().parents[2] / ".github/workflows/ai-upstream-watch.yml"
        self.script = textwrap.dedent(source.read_text().split("        run: |\n", 1)[1])
        cli = self.path / "gh"
        cli.write_text('#!/bin/sh\necho "$@" >> "$CALLS"\n')
        cli.chmod(0o755)
        self.env = dict(os.environ, PATH=str(self.path) + ":" + os.environ["PATH"],
                        GITHUB_REPOSITORY="local/fixture", GITHUB_STEP_SUMMARY=str(self.path / "summary"),
                        CALLS=str(self.path / "calls"))

    def git(self, *args):
        return subprocess.check_output(["git", *args], cwd=self.repo, stderr=subprocess.DEVNULL, text=True).strip()

    def commit(self, file, text):
        (self.repo / file).write_text(text)
        self.git("add", file)
        self.git("commit", "-qm", text)

    def advance(self, name):
        self.git("checkout", "-q", "main")
        self.commit(name, "official")
        self.git("push", str(self.official), "main")
        self.git("checkout", "-q", "ai-simple-rebuild")

    def run_watch(self):
        self.git("checkout", "--detach", "ai-simple-rebuild")
        return subprocess.run(["bash", "-c", self.script], cwd=self.repo, env=self.env, capture_output=True, text=True)

    def test_unchanged(self):
        self.assertEqual(self.run_watch().returncode, 0)
        self.assertFalse((self.path / "calls").exists())

    def test_candidate_and_existing_candidate(self):
        self.advance("official.txt")
        base = self.git("rev-parse", "ai-simple-rebuild")
        for _ in range(2):
            result = self.run_watch()
            self.assertEqual(result.returncode, 0, result.stderr)
        refs = self.git("ls-remote", "--heads", "origin")
        self.assertEqual(len(refs.splitlines()), 2)
        self.assertIn(base + "\trefs/heads/ai-simple-rebuild", refs)
        calls = (self.path / "calls").read_text()
        self.assertIn("workflow run unit-tests.yml --ref ai-upstream-", calls)
        self.assertIn("workflow run build.yml --ref ai-upstream-", calls)
        self.assertIn("pr create --base ai-simple-rebuild", calls)

    def test_conflict(self):
        self.advance("shared")
        self.assertNotEqual(self.run_watch().returncode, 0)
        self.assertFalse((self.path / "calls").exists())
        self.assertEqual(len(self.git("ls-remote", "--heads", "origin").splitlines()), 1)
