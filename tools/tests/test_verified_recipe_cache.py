import importlib.util
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools/components"))
spec = importlib.util.spec_from_file_location("verified_cache", ROOT / "tools/components/verified-recipe-cache.py")
cache = importlib.util.module_from_spec(spec)
spec.loader.exec_module(cache)


class RecipeCacheTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        subprocess.run(["git", "init", "-q", str(self.root)], check=True)
        registry = {}
        for name in cache.NAMES:
            src = "tools/" + name + "/source"
            output = "app/src/main/assets/linuxfs/usr/local/bin/" + name
            for p, data in ((src, b"source"), (output, b"output")):
                path = self.root / p
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_bytes(data)
            (self.root / output).chmod(0o755)
            registry[name] = {"inputs": [src], "outputs": [output]}
        self.reg = self.root / cache.prepare.REGISTRY
        self.reg.parent.mkdir(parents=True, exist_ok=True)
        self.reg.write_text(json.dumps(registry))
        subprocess.run(["git", "-C", str(self.root), "add", "tools"], check=True)
        for name, recipe in registry.items():
            path = self.root / (cache.RECORDS + name + ".json")
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(json.dumps({"component": name,
                                        "input_sha256": cache.prepare.identity(name, self.root),
                                        "outputs": {p: cache.prepare.digest(self.root / p) for p in recipe["outputs"]}}))
        self.out = self.root / registry[cache.NAMES[0]]["outputs"][0]

    def test_current_outputs_and_records_are_reusable(self):
        self.assertTrue(cache.verify(self.root))
        self.assertEqual(len(cache.output_paths(self.root)), 8)

    def test_input_changes_invalidate_record_and_cache_key(self):
        env = {"ImageOS": "ubuntu24", "ImageVersion": "20261222", "RUNNER_OS": "Linux", "RUNNER_ARCH": "X64"}
        old = cache.cache_key(self.root, env)
        self.assertNotEqual(old, cache.cache_key(self.root, dict(env, ImageVersion="20261223")))
        self.assertIsNone(cache.cache_key(self.root, {}))
        (self.root / "tools" / cache.NAMES[0] / "source").write_bytes(b"changed")
        self.assertNotEqual(old, cache.cache_key(self.root, env))
        with self.assertRaisesRegex(ValueError, "identity"): cache.verify(self.root)

    def test_tampered_or_missing_output_rejected(self):
        self.out.write_bytes(b"tampered")
        with self.assertRaisesRegex(ValueError, "hash"): cache.verify(self.root)
        self.out.unlink()
        with self.assertRaisesRegex(ValueError, "hash"): cache.verify(self.root)

    def test_symlink_or_nonexecutable_rejected(self):
        self.out.chmod(0o644)
        with self.assertRaisesRegex(ValueError, "executable"): cache.verify(self.root)
        self.out.unlink()
        self.out.symlink_to("/etc/hosts")
        with self.assertRaisesRegex(ValueError, "Symlink"): cache.verify(self.root)

    def test_record_with_missing_or_extra_outputs_rejected(self):
        path = self.root / (cache.RECORDS + cache.NAMES[0] + ".json")
        record = json.loads(path.read_text())
        record["outputs"]["extra"] = "0" * 64
        path.write_text(json.dumps(record))
        with self.assertRaisesRegex(ValueError, "inventory"): cache.verify(self.root)

    def test_registry_cannot_select_outside_native_paths(self):
        recipes = json.loads(self.reg.read_text())
        recipes[cache.NAMES[0]]["outputs"] = ["app/src/main/assets/linuxfs/../private"]
        self.reg.write_text(json.dumps(recipes))
        with self.assertRaisesRegex(ValueError, "Unexpected"): cache.output_paths(self.root)


if __name__ == "__main__":
    unittest.main()
