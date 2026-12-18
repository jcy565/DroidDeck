import hashlib
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
import warnings
from zipfile import ZipFile

from verify_bundle import APK, PACKAGE, verify


COMMIT = "a" * 40
RUN = "123"
PIN = "b" * 64
APK_BYTES = b"test fixture for the APK payload"
DIGEST = hashlib.sha256(APK_BYTES).hexdigest()


class VerifyBundleTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.path = Path(temp.name) / "droiddeck-apk.zip"

    def write(self, *, apk=APK_BYTES, edits=None, raw_info=None, duplicate=False):
        metadata = dict(package=PACKAGE, commit=COMMIT, run=RUN, versionCode=29,
                        signer=PIN, status="awaiting-local-signature", sha256=DIGEST)
        metadata.update(edits or {})
        with ZipFile(self.path, "w") as bundle:
            bundle.writestr("build-info.json", raw_info or json.dumps(metadata))
            bundle.writestr("ai-build-signer.txt", PIN + "\n")
            bundle.writestr("apk.sha256", f"{DIGEST}  {APK}\n")
            bundle.writestr(APK, apk)
            if duplicate:
                with warnings.catch_warnings():
                    warnings.simplefilter("ignore", UserWarning)
                    bundle.writestr(APK, b"other")

    def test_accepts_candidate_with_exact_provenance_and_newer_code(self):
        self.write()
        digest = hashlib.sha256(self.path.read_bytes()).hexdigest()
        self.assertEqual(verify(self.path, COMMIT, RUN, PIN, 28, "sha256:" + digest)["versionCode"], 29)
        with self.assertRaisesRegex(ValueError, "GitHub artifact digest"):
            verify(self.path, COMMIT, RUN, PIN, artifact_digest="sha256:" + PIN)

    def test_rejects_wrong_commit_run_or_signer(self):
        self.write()
        for commit, run, pin in [("c" * 40, RUN, PIN), (COMMIT, "124", PIN), (COMMIT, RUN, "c" * 64)]:
            with self.subTest(commit=commit, run=run, pin=pin), self.assertRaises(ValueError):
                verify(self.path, commit, run, pin)

    def test_rejects_same_version_or_unexpected_metadata(self):
        self.write()
        with self.assertRaisesRegex(ValueError, "not newer"):
            verify(self.path, COMMIT, RUN, PIN, 29)
        for edit in [dict(versionCode="29"), dict(package="com.droiddeck.launcher"), dict(status="released")]:
            self.write(edits=edit)
            with self.subTest(edit=edit), self.assertRaises(ValueError):
                verify(self.path, COMMIT, RUN, PIN)

    def test_rejects_tampered_apk_or_duplicate_data(self):
        self.write(apk=b"wrong")
        with self.assertRaisesRegex(ValueError, "APK bytes"):
            verify(self.path, COMMIT, RUN, PIN)
        self.write(duplicate=True)
        with self.assertRaisesRegex(ValueError, "duplicate"):
            verify(self.path, COMMIT, RUN, PIN)
        self.write(raw_info='{"commit":"one","commit":"two"}')
        with self.assertRaisesRegex(ValueError, "Duplicate build-info"):
            verify(self.path, COMMIT, RUN, PIN)


if __name__ == "__main__":
    unittest.main()
