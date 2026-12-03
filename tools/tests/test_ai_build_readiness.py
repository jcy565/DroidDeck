"""Static regression guards for the independent explicit APK build route."""
import json
import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BRANCH = "ai-independent-apk-verification-next"


class IndependentBuildReadinessTest(unittest.TestCase):
    def setUp(self):
        self.workflow = (ROOT / ".github/workflows/build.yml").read_text(encoding="utf-8")
        self.gradle = (ROOT / "app/build.gradle").read_text(encoding="utf-8")

    def test_explicit_build_only_and_ocr_enabled(self):
        push = re.search(r"(?m)^  push:\n    branches: \[([^\n]+)\]", self.workflow)
        self.assertIsNotNone(push)
        self.assertIn(BRANCH, [v.strip() for v in push.group(1).split(",")])
        self.assertIn("  workflow_dispatch:\n", self.workflow)
        source = re.search(r"(?ms)^  source:\n(.*?)(?=^  [\w-]+:\n|\Z)", self.workflow)
        self.assertIsNotNone(source)
        gate = re.search(r"(?m)^    if: (.+)$", source.group(1))
        self.assertIsNotNone(gate)
        # Require the actual compound condition, not merely the presence of
        # the branch name and marker in unrelated parts of the expression.
        condition = re.fullmatch(
            r"\$\{\{ \(github\.event_name != 'pull_request' \|\| !github\.event\.pull_request\.draft\) && "
            r"\(github\.event_name != 'push' \|\| !contains\(fromJSON\('([^']+)'\), github\.ref_name\) "
            r"\|\| contains\(github\.event\.head_commit\.message, '\[build apk\]'\)\) \}\}",
            gate.group(1),
        )
        self.assertIsNotNone(condition)
        self.assertIn(BRANCH, json.loads(condition.group(1)))
        ocr = re.search(r"ORG_GRADLE_PROJECT_experimentalImageOcr: .*?fromJSON\('([^']+)'\)", self.workflow)
        self.assertIsNotNone(ocr)
        self.assertIn(BRANCH, json.loads(ocr.group(1)))
        self.assertIn("getOrElse('false') == 'true'", self.gradle)
        self.assertRegex(self.gradle, r"experimentalLocalAi = providers\.gradleProperty\('experimentalLocalAi'\)\.getOrElse\('false'\)")
        self.assertIn('applicationId "com.droiddeck.launcher.ai"', self.gradle)

    def test_review_branch_requires_explicit_build_and_holds_installable_artifacts(self):
        import yaml

        workflow = yaml.safe_load(self.workflow)
        branch = 'ai-credential-encryption-review-next'
        triggers = workflow.get('on', workflow.get(True))
        self.assertIn(branch, triggers['push']['branches'])
        jobs = workflow['jobs']
        gate = jobs['source']['if']
        self.assertIn(branch, json.loads(re.search(r"fromJSON\('([^']+)'\)", gate).group(1)))
        self.assertIn("contains(github.event.head_commit.message, '[build apk]')", gate)
        self.assertEqual(jobs['checks']['if'], "${{ !cancelled() && " + gate[4:])
        steps = jobs['build']['steps']
        for name in ('droiddeck-apk', 'droiddeck-packs'):
            matches = [s for s in steps if s.get('with', {}).get('name') == name]
            self.assertEqual(len(matches), 1)
            self.assertEqual(matches[0]['if'], f"github.ref_name != '{branch}'")
        diagnostic = next(s for s in steps if s.get('with', {}).get('name') == 'diagnostic-apk-tests-failed')
        self.assertIn(f"github.ref_name != '{branch}'", diagnostic['if'])
        self.assertIn("failure()", diagnostic['if'])
        self.assertIn("steps.unit-tests.outcome == 'failure'", diagnostic['if'])

    def test_official_publish_guards_are_retained(self):
        for job in ("sign", "packs", "announce", "catalog"):
            block = re.search(rf"(?ms)^  {job}:\n(.*?)(?=^  [\w-]+:\n|\Z)", self.workflow)
            self.assertIsNotNone(block)
            guard = re.search(r"(?m)^    if: (.+)$", block.group(1))
            self.assertIsNotNone(guard)
            self.assertIn("github.ref == 'refs/heads/main'", guard.group(1))
            self.assertIn("github.event_name != 'pull_request'", guard.group(1))

    def test_failed_test_artifact_stays_diagnostic(self):
        step = self.workflow.split("      - name: Retain checked APK for failed test investigation\n", 1)[1].split("\n      #", 1)[0]
        self.assertIn(BRANCH, step)
        self.assertIn("failure()", step)
        self.assertIn("steps.unit-tests.outcome == 'failure'", step)
        self.assertIn("github.ref_name != 'ai-credential-encryption-review-next'", step)
        self.assertIn("name: diagnostic-apk-tests-failed", step)
        self.assertIn("Check human authorship", self.workflow)
        self.assertIn("No private key in the tree", self.workflow)


if __name__ == "__main__":
    unittest.main()
