"""Cache only explicitly declared native outputs, bound to their recipe identities.

The current build still packs and verifies components against its exact source tree.
A missing or invalid cache is never a reason to skip a recipe.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import sys

import prepare

NAMES = ("dirt-ws2", "upscale-bridges", "fossilize", "lsfg-npu")
RECORDS = "app/build/component-records/"
ALLOWED = ("app/src/main/assets/linuxfs/", "app/build/prepared-assets/")


def safe_path(root, relative):
    pure = PurePosixPath(relative)
    if (pure.is_absolute() or ".." in pure.parts or "\\" in relative or
        pure.as_posix() != relative or not (
            relative.startswith(ALLOWED) or relative.startswith(RECORDS))):
        raise ValueError("Unexpected native cache path")
    path = root / relative
    # Reject symlinks in every relative path component, not just the leaf.
    for prefix in [path, *path.parents]:
        if prefix == root:
            break
        if prefix.is_symlink():
            raise ValueError("Symlink in native cache path")
    if not path.resolve().is_relative_to(root.resolve()):
        raise ValueError("Native cache path escaped workspace")
    return path


def output_paths(root=prepare.ROOT):
    recipes = prepare.registry(root)
    paths = []
    for name in NAMES:
        outputs = recipes[name]["outputs"]
        if not outputs or len(outputs) != len(set(outputs)):
            raise ValueError("Missing or duplicate recipe outputs")
        if any(not p.startswith(ALLOWED) for p in outputs):
            raise ValueError("Recipe has outputs outside the native cache scope")
        paths.extend(outputs + [RECORDS + name + ".json"])
    if len(paths) != len(set(paths)):
        raise ValueError("Native recipes share a cache output")
    for p in paths:
        safe_path(root, p)
    return paths


def cache_key(root=prepare.ROOT, env=os.environ):
    # Never restore build-host native binaries across unknown OS image/toolchain versions.
    os_image, version = env.get("ImageOS"), env.get("ImageVersion")
    if not os_image or not version:
        return None
    data = {
        "version": 1,
        "image": [os_image, version, env.get("RUNNER_OS"), env.get("RUNNER_ARCH")],
        "recipes": {name: prepare.identity(name, root) for name in NAMES},
        "verifier": prepare.digest(Path(__file__)),
    }
    return "native-recipes-v1-" + hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()


def verify(root=prepare.ROOT):
    output_paths(root)
    recipes = prepare.registry(root)
    for name in NAMES:
        record = json.loads(safe_path(root, RECORDS + name + ".json").read_text())
        expected = set(recipes[name]["outputs"])
        if (set(record) != {"component", "input_sha256", "outputs"} or
            record["component"] != name or record["input_sha256"] != prepare.identity(name, root) or
            not isinstance(record["outputs"], dict) or set(record["outputs"]) != expected):
            raise ValueError("Recipe cache identity or output inventory mismatch: " + name)
        for relative, digest in record["outputs"].items():
            f = safe_path(root, relative)
            if not f.is_file() or prepare.digest(f) != digest:
                raise ValueError("Recipe cache output hash mismatch: " + relative)
            if "/usr/local/bin/" in relative and not os.access(f, os.X_OK):
                raise ValueError("Recipe cache executable mode mismatch: " + relative)
    return True


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=["plan", "verify", "prepare"])
    args = parser.parse_args()
    if args.command == "plan":
        paths = output_paths()
        key = cache_key()
        dest = os.environ.get("GITHUB_OUTPUT")
        if dest:
            with open(dest, "a") as stream:
                stream.write("enabled=" + str(key is not None).lower() + "\n")
                stream.write("key=" + (key or "disabled") + "\n")
                stream.write("paths<<NATIVE_PATHS\n" + "\n".join(paths) + "\nNATIVE_PATHS\n")
        print("Native recipe cache " + ("planned" if key else "disabled: unknown runner image"))
    elif args.command == "verify":
        verify()
        print("Exact recipe identities, output hashes, paths and executable modes verified.")
    else:
        for recipe in NAMES:
            prepare.prepare(recipe)
        verify()
        print("All selected native recipes rebuilt and verified.")


if __name__ == "__main__":
    try:
        main()
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError) as exc:
        sys.exit(str(exc))
