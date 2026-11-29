#!/usr/bin/env python3
"""Compare Go binary build metadata against a reviewed resolved module graph."""
import argparse
import json
from pathlib import Path


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def modules(text):
    decoder = json.JSONDecoder()
    result = {}
    while text.strip():
        text = text.lstrip()
        record, end = decoder.raw_decode(text)
        text = text[end:]
        name = record["Path"]
        require(name not in result, "Duplicate resolved module: " + name)
        result[name] = record
    return result


def verify(graph, metadata, toolchain="go1.27.4"):
    selected = modules(graph)
    lines = metadata.splitlines()
    require(bool(lines) and lines[0].endswith(": " + toolchain), "Wrong Go toolchain")
    seen = set()
    settings = {}
    pending = None
    main_path = None
    main_module = None
    for line in lines[1:]:
        fields = line.split()
        if not fields:
            continue
        kind = fields[0]
        if kind == "=>":
            require(pending is not None, "Unexpected replacement")
            replacement = pending
            require(len(fields) == 4 and fields[1:] ==
                    [replacement.get("Path"), replacement.get("Version"), replacement.get("Sum")],
                    "Unexpected replacement module")
            pending = None
            continue
        require(pending is None, "Missing replacement metadata")
        if kind == "path":
            require(len(fields) == 2 and main_path is None, "Invalid main path")
            main_path = fields[1]
        elif kind == "mod":
            require(len(fields) >= 3 and main_module is None, "Invalid main module")
            main_module = fields[1]
        elif kind == "dep":
            require(len(fields) in (3, 4), "Invalid dependency record")
            name = fields[1]
            require(name not in seen, "Duplicate binary dependency: " + name)
            seen.add(name)
            item = selected.get(name)
            require(item is not None and not item.get("Main"), "Unreviewed module: " + name)
            require(fields[2] == item.get("Version"), "Version mismatch: " + name)
            if item.get("Replace"):
                require(len(fields) == 3, "Unexpected original replacement checksum")
                pending = item["Replace"]
                require(bool(pending.get("Version")) and bool(pending.get("Sum")),
                        "Unreviewed or local replacement")
            else:
                require(len(fields) == 4 and fields[3] == item.get("Sum"),
                        "Checksum mismatch: " + name)
        elif kind == "build":
            key, sep, value = line.strip().split(None, 1)[1].partition("=")
            require(sep and key not in settings, "Invalid build setting")
            settings[key] = value
        else:
            raise ValueError("Unexpected build metadata record: " + kind)
    require(pending is None, "Missing final replacement metadata")
    require(main_path == "github.com/syncthing/syncthing/cmd/syncthing", "Wrong command")
    require(main_module == "github.com/syncthing/syncthing" and
            selected.get(main_module, {}).get("Main") is True, "Wrong main module")
    require(bool(seen), "No binary dependencies")
    for key, value in {"GOOS": "android", "GOARCH": "arm64", "CGO_ENABLED": "1"}.items():
        require(settings.get(key) == value, "Unexpected target setting: " + key)
    require("noupgrade" in settings.get("-tags", "").split(","), "Unexpected build tags")
    require("github.com/aws/aws-sdk-go" not in seen, "Legacy AWS dependency")
    return {"matched_binary_dependencies": len(seen), "resolved_module_records": len(selected),
            "toolchain": toolchain, "metadata_matches": True,
            "device_acceptance_verified": False, "release_approved": False}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("graph", type=Path)
    parser.add_argument("metadata", type=Path)
    args = parser.parse_args()
    print(json.dumps(verify(args.graph.read_text(), args.metadata.read_text()), indent=2))
