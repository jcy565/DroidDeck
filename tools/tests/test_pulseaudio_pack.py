import io
import os
from pathlib import Path
import subprocess
import sys
import tarfile
import tempfile
import unittest


PACK = Path(__file__).resolve().parents[1] / "aaudio-sink/pack.py"


class PulseAudioPackTest(unittest.TestCase):
    def test_rebuild_preserves_payload_modes_and_links(self):
        with tempfile.TemporaryDirectory() as tmp:
            tree = Path(tmp)
            module = tree / "module.so"
            module.write_bytes(b"module")
            module.chmod(0o755)
            (tree / "alias.so").symlink_to(module.name)
            command = [sys.executable, str(PACK), str(tree)]
            first = subprocess.check_output(command)
            for path in [*tree.iterdir(), tree]:
                os.utime(path, (10, 10), follow_symlinks=False)
            self.assertEqual(first, subprocess.check_output(command))
            with tarfile.open(fileobj=io.BytesIO(first)) as archive:
                self.assertEqual(archive.extractfile("./module.so").read(), b"module")
                self.assertEqual(archive.getmember("./module.so").mode, 0o755)
                self.assertEqual(archive.getmember("./alias.so").linkname, "module.so")
