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

    def test_store_build_uses_reviewed_toolchain(self):
        crate = ROOT / "app/src/main/rust/stores"
        self.assertRegex((crate / "rust-toolchain.version").read_text().strip(), r"^\d+\.\d+\.\d+$")
        self.assertRegex((crate / "cargo-ndk.version").read_text().strip(), r"^\d+\.\d+\.\d+$")
        self.assertIn("storeRustVersion, 'cargo', 'ndk'", self.gradle)
        self.assertIn("storeRustVersion, 'rustc'", self.gradle)
        self.assertIn("storeCargoNdkVersion", self.gradle)
        self.assertNotIn("'run', 'stable', 'cargo', 'ndk'", self.gradle)
        self.assertIn("store-toolchain.txt", self.workflow)
        self.assertIn('rustup run "$(cat rust-toolchain.version)" cargo test --locked', self.workflow)
        local = (ROOT / "tools/build_local.sh").read_text(encoding="utf-8")
        for name in ("rust-toolchain.version", "cargo-ndk.version"):
            self.assertIn(name, local)
            self.assertIn(name, self.workflow)
            self.assertIn(name, self.gradle)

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
        for artifact in ('droiddeck-apk', 'droiddeck-packs'):
            upload = self.workflow.split("name: " + artifact + "\n", 1)[0].rsplit("      - uses: actions/upload-artifact@v4", 1)[1]
            self.assertIn("if: github.ref_name != 'ai-credential-encryption-review-next'", upload)
        self.assertIn("name: diagnostic-apk-tests-failed", step)
        self.assertIn("Check human authorship", self.workflow)
        self.assertIn("No private key in the tree", self.workflow)


if __name__ == "__main__":
    unittest.main()
