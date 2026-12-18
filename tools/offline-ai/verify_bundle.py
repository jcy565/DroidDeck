"""Check a downloaded CI artifact without installing or signing its APK."""
import argparse
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZipFile


PACKAGE = "com.droiddeck.launcher.ai"
APK = "app-release.apk"
ROOT = Path(__file__).resolve().parent


def unique_json(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"Duplicate build-info field: {key}")
        result[key] = value
    return result


def small_file(archive, name, limit):
    if archive.getinfo(name).file_size > limit:
        raise ValueError(f"Unexpected size for {name}")
    return archive.read(name)


def verify(bundle, expected_commit, expected_run, pin, installed_code=None, artifact_digest=None):
    if not re.fullmatch(r"[0-9a-f]{40}", expected_commit) or not re.fullmatch(r"[1-9]\d*", expected_run):
        raise ValueError("Expected a full Git commit SHA and a numeric GitHub run ID")
    if not re.fullmatch(r"[0-9a-f]{64}", pin):
        raise ValueError("Invalid expected signer pin")
    with bundle.open("rb") as raw:
        if artifact_digest is not None:
            digest = artifact_digest.removeprefix("sha256:")
            if not re.fullmatch(r"[0-9a-f]{64}", digest):
                raise ValueError("Invalid GitHub artifact digest")
            if hashlib.file_digest(raw, "sha256").hexdigest() != digest:
                raise ValueError("ZIP does not match the GitHub artifact digest")
            raw.seek(0)
        with ZipFile(raw) as archive:
            return verify_contents(archive, expected_commit, expected_run, pin, installed_code)


def verify_contents(archive, expected_commit, expected_run, pin, installed_code):
    names = archive.namelist()
    required = (APK, "apk.sha256", "build-info.json", "ai-build-signer.txt")
    if any(names.count(name) != 1 for name in required):
        raise ValueError("Missing or duplicate APK or build metadata")
    info = json.loads(small_file(archive, "build-info.json", 65536), object_pairs_hook=unique_json)
    if not isinstance(info, dict) or info.get("commit") != expected_commit or info.get("run") != expected_run:
        raise ValueError("This bundle is not from the expected commit and run")
    if info.get("package") != PACKAGE or info.get("status") != "awaiting-local-signature":
        raise ValueError("Expected a DroidDeck AI candidate awaiting local signing")
    actual_pin = small_file(archive, "ai-build-signer.txt", 128).decode("ascii").strip()
    if info.get("signer") != pin or actual_pin != pin:
        raise ValueError("Release signer pin mismatch")
    code = info.get("versionCode")
    if type(code) is not int or not 22 < code <= 2100000000:
        raise ValueError("Invalid APK version code")
    if installed_code is not None and code <= installed_code:
        raise ValueError("This build is not newer than the installed build")
    declared = small_file(archive, "apk.sha256", 256).decode("ascii").strip()
    checksum = re.fullmatch(r"([0-9a-f]{64})  app-release\.apk", declared)
    if not checksum or checksum.group(1) != info.get("sha256"):
        raise ValueError("APK hash declarations do not match")
    if not 0 < archive.getinfo(APK).file_size <= 1024**3:
        raise ValueError("Unexpected APK size")
    with archive.open(APK) as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != checksum.group(1):
            raise ValueError("APK bytes do not match declared hash")
    return info


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("bundle", type=Path)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--run", required=True)
    parser.add_argument("--artifact-sha256", required=True, help="Digest from the GitHub Actions artifact record")
    parser.add_argument("--installed-code", type=int)
    args = parser.parse_args()
    pin = (ROOT / "ai-build-signer.txt").read_text().strip()
    info = verify(args.bundle, args.commit, args.run, pin, args.installed_code, args.artifact_sha256)
    print(f"Verified CI candidate {info['commit']} · versionCode {info['versionCode']}")
    print("APK signature and on-device update are separate checks.")


if __name__ == "__main__":
    main()
