"""Prepare a non-installable owner-signing input from a freshly reviewed CI APK."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import zipfile

from apk_inventory import checked_files, inventory

SIGNATURE = re.compile(r"META-INF/(?:MANIFEST[.]MF|[^/]+[.](?:SF|RSA|DSA|EC))", re.I)
QUARANTINED = {
    "8c10d68b3a9e9e48b1caab45299ffda436f2cb18a03577f82ff6e959b10889b6",
    "a810b62659f34abb90eb5756c3f18e1ace550c1c45f9314f2e0f613a3d31577d",
}

def sha256(path):
    with open(path, "rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def payload(path):
    return {name: entry for name, entry in inventory(path).items()
            if not SIGNATURE.fullmatch(name)}

def prepare(source, target, expected):
    if expected in QUARANTINED or sha256(source) != expected:
        raise ValueError("Input is quarantined or differs from the reviewed digest")
    with zipfile.ZipFile(source) as src:
        files = checked_files(src)
        if "AndroidManifest.xml" not in files or "classes.dex" not in files:
            raise ValueError("Missing APK entries")
        if not any(SIGNATURE.fullmatch(name) for name in files):
            raise ValueError("Expected reviewed signed input")
        with target.open("xb") as raw:
            try:
                with zipfile.ZipFile(raw, "w", allowZip64=False) as dst:
                    for name, info in files.items():
                        if SIGNATURE.fullmatch(name):
                            continue
                        copied = zipfile.ZipInfo(name, info.date_time)
                        copied.compress_type = info.compress_type
                        copied.external_attr = info.external_attr
                        copied.create_system = info.create_system
                        with src.open(info) as source_stream, dst.open(copied, "w") as dest:
                            shutil.copyfileobj(source_stream, dest, 1024 * 1024)
                raw.flush()
                if inventory(target) != payload(source):
                    raise ValueError("Unsigned payload differs from reviewed APK")
            except BaseException:
                target.unlink()
                raise

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source", type=Path)
    parser.add_argument("target", type=Path)
    parser.add_argument("reviewed_sha256")
    args = parser.parse_args()
    prepare(args.source, args.target, args.reviewed_sha256)
    print(json.dumps({"reviewed_signed_sha256": args.reviewed_sha256,
                      "unsigned_sha256": sha256(args.target)}, sort_keys=True))

if __name__ == "__main__":
    main()
