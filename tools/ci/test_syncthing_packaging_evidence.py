import hashlib
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile

import syncthing_packaging_evidence as evidence

REV = "a" * 40


class EvidenceTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.native = self.root / "input.so"
        self.native.write_bytes(b"fixture")
        self.apk = self.root / "fixture.apk"

    def write_apk(self, entries):
        with zipfile.ZipFile(self.apk, "w") as archive:
            for name, data in entries:
                archive.writestr(name, data)

    def test_identical_bytes_are_not_safety_verdict(self):
        before = evidence.input_snapshot(self.native, REV)
        self.write_apk([(evidence.MEMBER, b"fixture")])
        result = evidence.packaged_snapshot(self.apk, before, REV)
        self.assertEqual(before["prepackaging"]["sha256"], hashlib.sha256(b"fixture").hexdigest())
        self.assertTrue(result["same_component_bytes"])
        self.assertFalse(result["independent_provenance_verified"])
        self.assertFalse(result["device_acceptance"])

    def test_different_bytes_are_preserved_as_difference(self):
        before = evidence.input_snapshot(self.native, REV)
        self.write_apk([(evidence.MEMBER, b"changed")])
        original_apk = self.apk.read_bytes()
        result = evidence.packaged_snapshot(self.apk, before, REV)
        self.assertFalse(result["same_component_bytes"])
        self.assertEqual(self.apk.read_bytes(), original_apk)
        self.assertEqual(self.native.read_bytes(), b"fixture")

    def test_missing_and_duplicate_member_rejected(self):
        before = evidence.input_snapshot(self.native, REV)
        self.write_apk([("other", b"fixture")])
        with self.assertRaises(ValueError):
            evidence.packaged_snapshot(self.apk, before, REV)
        with warnings.catch_warnings():
            warnings.simplefilter("ignore", UserWarning)
            self.write_apk([(evidence.MEMBER, b"a"), (evidence.MEMBER, b"b")])
        with self.assertRaises(ValueError):
            evidence.packaged_snapshot(self.apk, before, REV)

    def test_invalid_revision_and_empty_input_rejected(self):
        with self.assertRaises(ValueError):
            evidence.input_snapshot(self.native, "main")
        before = evidence.input_snapshot(self.native, REV)
        self.write_apk([(evidence.MEMBER, b"fixture")])
        with self.assertRaises(ValueError):
            evidence.packaged_snapshot(self.apk, before, "b" * 40)
        self.native.write_bytes(b"")
        with self.assertRaises(ValueError):
            evidence.input_snapshot(self.native, REV)


if __name__ == "__main__":
    unittest.main()
