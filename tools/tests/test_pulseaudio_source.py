import hashlib
import io
import os
from pathlib import Path
import shutil
import subprocess
import tarfile
import tempfile
import unittest


RECIPE = Path(__file__).resolve().parents[1] / "components/recipes/pulseaudio-source.sh"
HEADER = Path("src/pulsecore/module.h")


class PulseAudioSourceTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.work = self.root / "work"
        self.work.mkdir()
        self.source = self.root / "upstream.tar.gz"
        with tarfile.open(self.source, "w:gz") as archive:
            member = tarfile.TarInfo(f"upstream/{HEADER}")
            member.size = len(b"header")
            archive.addfile(member, io.BytesIO(b"header"))
        self.env = dict(os.environ, COMPONENT_SOURCE_URL=self.source.as_uri(),
                        COMPONENT_SOURCE_SHA256=hashlib.sha256(self.source.read_bytes()).hexdigest())
        self.cache = self.work / "pa-source-cache/pa.tar.gz"
        self.tree = self.work / "pa13"

    def run_recipe(self, success):
        result = subprocess.run(["bash", str(RECIPE)], cwd=self.work, env=self.env,
                                capture_output=True, text=True, timeout=15)
        self.assertEqual(result.returncode == 0, success, result.stderr)
        self.assertEqual(list(self.work.glob(".pa-source.*")), [])
        return result.stderr

    def test_verified_download_and_offline_cache_hit(self):
        self.run_recipe(True)
        self.assertEqual(self.cache.read_bytes(), self.source.read_bytes())
        self.assertEqual((self.tree / HEADER).read_bytes(), b"header")
        self.source.unlink()
        shutil.rmtree(self.tree)
        self.run_recipe(True)
        self.assertEqual((self.tree / HEADER).read_bytes(), b"header")

    def test_bad_download_does_not_populate_cache(self):
        self.source.write_bytes(b"wrong download")
        self.run_recipe(False)
        self.assertFalse(self.cache.exists())
        self.assertFalse(self.tree.exists())

    def test_corrupt_cache_rejected_before_extraction(self):
        self.cache.parent.mkdir()
        self.cache.write_bytes(b"corrupt")
        self.run_recipe(False)
        self.assertEqual(self.cache.read_bytes(), b"corrupt")
        self.assertFalse(self.tree.exists())

    def test_existing_tree_preserved(self):
        self.tree.mkdir()
        marker = self.tree / "local"
        marker.write_bytes(b"preserve")
        self.assertIn("existing pa13", self.run_recipe(False))
        self.assertEqual(marker.read_bytes(), b"preserve")
        self.assertFalse((self.tree / HEADER).exists())

    def test_symlink_archive_rejected(self):
        self.cache.parent.mkdir()
        self.cache.symlink_to(self.source)
        self.assertIn("symbolic-link", self.run_recipe(False))
        self.assertFalse(self.tree.exists())

    def test_symlink_cache_directory_rejected(self):
        outside = self.root / "outside"
        outside.mkdir()
        self.cache.parent.symlink_to(outside, target_is_directory=True)
        self.assertIn("symbolic-link", self.run_recipe(False))
        self.assertEqual(list(outside.iterdir()), [])
        self.assertFalse(self.tree.exists())
