import tempfile
from pathlib import Path
import unittest
import warnings
import zipfile

from prepare_owner_signing_input import prepare, sha256, payload, QUARANTINED
from apk_inventory import inventory

class OwnerInputTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.source = self.root / "signed.apk"
        self.target = self.root / "unsigned.apk"
        with zipfile.ZipFile(self.source, "w") as apk:
            apk.writestr("AndroidManifest.xml", b"manifest")
            apk.writestr("classes.dex", b"code", compress_type=zipfile.ZIP_DEFLATED)
            apk.writestr("lib/arm64-v8a/libtest.so", b"native")
            apk.writestr("META-INF/MANIFEST.MF", b"manifest")
            apk.writestr("META-INF/TESTKEY.SF", b"signature")
            apk.writestr("META-INF/TESTKEY.RSA", b"certificate")

    def test_preserve_payload_and_remove_signatures(self):
        before = sha256(self.source)
        prepare(self.source, self.target, before)
        self.assertEqual(inventory(self.target), payload(self.source))
        self.assertEqual(sha256(self.source), before)
        with zipfile.ZipFile(self.target) as apk:
            self.assertEqual(apk.getinfo("classes.dex").compress_type, zipfile.ZIP_DEFLATED)
            self.assertEqual(apk.getinfo("lib/arm64-v8a/libtest.so").compress_type, zipfile.ZIP_STORED)

    def test_reject_wrong_or_held_digest(self):
        for digest in ["0" * 64, *QUARANTINED]:
            with self.subTest(digest=digest), self.assertRaises(ValueError):
                prepare(self.source, self.target, digest)
            self.assertFalse(self.target.exists())

    def test_reject_duplicate_names(self):
        with warnings.catch_warnings():
            warnings.simplefilter("ignore")
            with zipfile.ZipFile(self.source, "a") as apk:
                apk.writestr("classes.dex", b"duplicate")
        with self.assertRaises(ValueError):
            prepare(self.source, self.target, sha256(self.source))
        self.assertFalse(self.target.exists())

    def test_never_overwrite(self):
        self.target.write_bytes(b"existing")
        with self.assertRaises(FileExistsError):
            prepare(self.source, self.target, sha256(self.source))
        self.assertEqual(self.target.read_bytes(), b"existing")

if __name__ == "__main__":
    unittest.main()
