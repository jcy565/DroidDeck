#!/usr/bin/env python3
"""Replay a reviewed Syncthing source candidate in a new disposable directory."""
import argparse
from contextlib import nullcontext
import hashlib
import json
import pathlib
import shutil
import subprocess
import tempfile
import zipfile


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def require(condition, message):
    if not condition:
        raise ValueError(message)


def check_files(root, expected):
    for name, value in expected.items():
        path = root / name
        require(path.is_file() and not path.is_symlink(), f"Missing regular file: {name}")
        require(digest(path) == value, f"Unexpected hash: {name}")


def git(cwd, *args):
    return subprocess.check_output(["git", *args], cwd=cwd, text=True).strip()


def replay(baseline, archive, lock_path, output):
    lock = json.loads(lock_path.read_text())
    require(lock["schema"] == 1, "Unsupported lock schema")
    require(git(baseline, "rev-parse", "HEAD") == lock["syncthing_commit"],
            "Unexpected upstream source commit")
    require(not git(baseline, "status", "--porcelain", "--untracked-files=all"),
            "Baseline source is dirty")
    check_files(baseline, lock["baseline_sha256"])
    require(git(baseline, "hash-object", "internal/blob/s3/s3.go") ==
            "e86de4f10db1c009113dc8e9dbed7a9f9b0f72b3", "Unexpected S3 baseline")
    vendored = archive.is_dir()
    if vendored:
        check_files(archive, lock["patch_sha256"])
    else:
        require(archive.is_file() and not archive.is_symlink(), "Missing report ZIP")
        require(archive.stat().st_size <= 4 * 1024 * 1024, "Report ZIP too large")
        require(digest(archive) == lock["report_zip_sha256"], "Report ZIP hash mismatch")
    require(not output.exists() and not output.is_symlink(), "Output already exists")
    allowed = {
        "candidate-dependency.diff": {"go.mod", "go.sum"},
        "aws-v2-source.diff": {"internal/blob/s3/s3.go"},
    }
    require(set(lock["patch_sha256"]) == set(allowed), "Unexpected patch set")
    with tempfile.TemporaryDirectory(prefix=".syncthing-replay-", dir=output.parent) as tmp:
        tmp = pathlib.Path(tmp)
        source = tmp / "source"
        shutil.copytree(baseline, source, symlinks=True, ignore=shutil.ignore_patterns(".git"))
        with (nullcontext(None) if vendored else zipfile.ZipFile(archive)) as report:
            if report is not None:
                require(len(report.namelist()) == len(set(report.namelist())), "Duplicate ZIP members")
            for name, paths in allowed.items():
                patch = tmp / name
                if report is None:
                    shutil.copyfile(archive / name, patch)
                else:
                    info = report.getinfo(name)
                    require(not info.is_dir() and info.file_size <= 1024 * 1024, "Invalid patch member")
                    patch.write_bytes(report.read(info))
                require(digest(patch) == lock["patch_sha256"][name], "Patch hash mismatch")
                changes = git(source, "apply", "--numstat", str(patch)).splitlines()
                require({line.split("\t")[-1] for line in changes} == paths and
                        len(changes) == len(paths), "Unexpected patch paths")
                git(source, "apply", "--check", str(patch))
                git(source, "apply", str(patch))
        check_files(source, lock["candidate_sha256"])
        source.rename(output)
    print("Exact reviewed source replay succeeded; no binary or APK built.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("baseline", type=pathlib.Path)
    parser.add_argument("archive", type=pathlib.Path)
    parser.add_argument("lock", type=pathlib.Path)
    parser.add_argument("output", type=pathlib.Path)
    args = parser.parse_args()
    replay(args.baseline.resolve(), args.archive.resolve(), args.lock.resolve(),
           args.output.absolute())
