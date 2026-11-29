"""Read-only Syncthing packaging evidence; not an APK safety verdict."""
import argparse
import hashlib
import json
import re
from pathlib import Path
import zipfile

MEMBER = "lib/arm64-v8a/libsyncthingnative.so"
MAX_MEMBER_BYTES = 128 * 1024 * 1024


def digest_stream(stream, expected_size):
    if not 0 < expected_size <= MAX_MEMBER_BYTES:
        raise ValueError("Unexpected component size")
    digest = hashlib.sha256()
    size = 0
    while True:
        chunk = stream.read(1024 * 1024)
        if not chunk:
            break
        size += len(chunk)
        if size > expected_size:
            raise ValueError("Component size changed")
        digest.update(chunk)
    if size != expected_size:
        raise ValueError("Component size changed")
    return {"sha256": digest.hexdigest(), "size": size}


def input_snapshot(path, source_revision):
    if not re.fullmatch(r"[0-9a-f]{40}", source_revision):
        raise ValueError("Expected full source commit SHA")
    path = Path(path)
    if path.is_symlink() or not path.is_file():
        raise ValueError("Expected a regular input file")
    with path.open("rb") as stream:
        component = digest_stream(stream, path.stat().st_size)
    return {"schema": 1, "source_revision": source_revision, "member": MEMBER,
            "prepackaging": component}


def packaged_snapshot(path, earlier, source_revision):
    if not re.fullmatch(r"[0-9a-f]{40}", source_revision):
        raise ValueError("Expected full source commit SHA")
    if (earlier.get("schema") != 1 or earlier.get("source_revision") != source_revision
            or earlier.get("member") != MEMBER):
        raise ValueError("Input evidence does not match source or member")
    before = earlier.get("prepackaging")
    if (not isinstance(before, dict)
            or not isinstance(before.get("sha256"), str)
            or not re.fullmatch(r"[0-9a-f]{64}", before["sha256"])
            or type(before.get("size")) is not int
            or not 0 < before["size"] <= MAX_MEMBER_BYTES):
        raise ValueError("Invalid input evidence")
    with zipfile.ZipFile(path) as apk:
        entries = [info for info in apk.infolist() if info.filename == MEMBER]
        if len(entries) != 1 or entries[0].is_dir():
            raise ValueError("Missing or duplicate Syncthing member")
        with apk.open(entries[0]) as stream:
            after = digest_stream(stream, entries[0].file_size)
    return {"schema": 1, "source_revision": source_revision, "member": MEMBER,
            "prepackaging": before, "packaged": after,
            "same_component_bytes": before == after,
            "independent_provenance_verified": False, "device_acceptance": False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    record = sub.add_parser("record-input")
    record.add_argument("input")
    record.add_argument("source_revision")
    compare = sub.add_parser("compare-packaged")
    compare.add_argument("apk")
    compare.add_argument("input_report")
    compare.add_argument("source_revision")
    args = parser.parse_args()
    if args.command == "record-input":
        report = input_snapshot(args.input, args.source_revision)
    else:
        with open(args.input_report, encoding="utf-8") as stream:
            report = packaged_snapshot(args.apk, json.load(stream), args.source_revision)
    print(json.dumps(report, indent=2, sort_keys=True))
    # Evidence only: callers must still enforce their independent release gates.


if __name__ == "__main__":
    main()
