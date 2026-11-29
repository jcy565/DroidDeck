"""Read-only APK inventory and comparison; does not establish APK safety."""
import argparse
import hashlib
import json
import zipfile

def checked_files(archive):
    """Return regular archive entries after rejecting ambiguous member names."""
    names = {}
    files = {}
    for entry in archive.infolist():
        name = entry.filename
        raw = entry.orig_filename
        if raw != name or '\\' in name or any(ord(c) < 32 or ord(c) == 127 for c in name):
            raise ValueError("Invalid ZIP entry name")
        directory = entry.is_dir()
        key = name[:-1] if directory else name
        if not key or any(part in ('', '.', '..') for part in key.split('/')):
            raise ValueError("Invalid ZIP entry path")
        if key in names:
            raise ValueError("Duplicate or conflicting ZIP entry: " + key)
        names[key] = directory
        if not directory:
            files[key] = entry
    for key in names:
        parts = key.split('/')
        for end in range(1, len(parts)):
            if names.get('/'.join(parts[:end])) is False:
                raise ValueError("ZIP file used as a directory")
    return files


def inventory(path):
    with zipfile.ZipFile(path) as apk:
        entries = {}
        for info in checked_files(apk).values():
            digest = hashlib.sha256()
            with apk.open(info) as stream:
                for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                    digest.update(chunk)
            entries[info.filename] = {"sha256": digest.hexdigest(), "size": info.file_size}
    return entries

def compare(old, new):
    touched = (old.keys() ^ new.keys()) | {k for k in old.keys() & new.keys() if old[k] != new[k]}
    review = sorted(k for k in touched if k == "AndroidManifest.xml" or k.startswith(("lib/", "assets/")) or k.endswith((".dex", ".so")))
    return {
        "review_required": review,
        "added": sorted(new.keys() - old.keys()),
        "removed": sorted(old.keys() - new.keys()),
        "changed": sorted(k for k in old.keys() & new.keys() if old[k] != new[k]),
        "manifest_changed": old.get("AndroidManifest.xml") != new.get("AndroidManifest.xml"),
    }

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk")
    parser.add_argument("--baseline")
    parser.add_argument("--baseline-report", help="Previous inventory JSON")
    args = parser.parse_args()
    if args.baseline and args.baseline_report:
        parser.error("Choose only one baseline")
    current = inventory(args.apk)
    result = {"entries": current}
    if args.baseline:
        result["comparison"] = compare(inventory(args.baseline), current)
    if args.baseline_report:
        with open(args.baseline_report, encoding="utf-8") as stream:
            previous = json.load(stream)["entries"]
        result["comparison"] = compare(previous, current)
    print(json.dumps(result, indent=2, sort_keys=True))

if __name__ == "__main__":
    main()
