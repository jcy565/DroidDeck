"""Known-advisory lookup for a resolved Go module graph; no binary execution."""
import argparse
import hashlib
import json
from datetime import datetime, timezone
from pathlib import Path
import re
from gradle_osv_audit import request_batch


def parse_stream(raw):
    decoder = json.JSONDecoder()
    offset = 0
    while offset < len(raw):
        while offset < len(raw) and raw[offset].isspace():
            offset += 1
        if offset == len(raw):
            break
        row, offset = decoder.raw_decode(raw, offset)
        if not isinstance(row, dict):
            raise ValueError("Invalid Go module record")
        yield row


def module_identity(row):
    name, version = row.get("Path"), row.get("Version")
    if (not isinstance(name, str) or not name or len(name) > 512
            or any(c.isspace() for c in name)
            or not isinstance(version, str) or not re.fullmatch(r"v[0-9]+\.[0-9]+\.[0-9]+(?:[-+][0-9A-Za-z.+-]+)?", version)):
        raise ValueError("Unversioned or invalid Go dependency; review required")
    return name, version


def audit(raw, go_version, revision, query=request_batch):
    if not re.fullmatch(r"[a-f0-9]{40}", revision) or not re.fullmatch(r"go[0-9]+\.[0-9]+\.[0-9]+", go_version):
        raise ValueError("Invalid source or toolchain identity")
    main = []
    replacements = []
    version = go_version[2:]
    coordinates = {("stdlib", version), ("toolchain", version)}
    records = list(parse_stream(raw))
    if not 1 < len(records) <= 2000:
        raise ValueError("Invalid module graph size")
    for row in records:
        if row.get("Main") is True:
            if not isinstance(row.get("Path"), str) or not row["Path"]:
                raise ValueError("Missing main module identity")
            main.append(row["Path"])
            continue
        if row.get("Error"):
            raise ValueError("Unresolved Go module")
        identity = module_identity(row)
        coordinates.add(identity)
        if row.get("Replace") is not None:
            replacement = row["Replace"]
            if not isinstance(replacement, dict):
                raise ValueError("Invalid module replacement")
            effective = module_identity(replacement)
            coordinates.add(effective)
            replacements.append({"requested": identity, "effective": effective})
    if len(main) != 1:
        raise ValueError("Expected one main module")
    packages = sorted(coordinates)
    findings = []
    for start in range(0, len(packages), 100):
        batch = packages[start:start + 100]
        result = query([{"package": {"ecosystem": "Go", "name": name}, "version": version}
                        for name, version in batch])
        rows = result.get("results") if isinstance(result, dict) else None
        if not isinstance(rows, list) or len(rows) != len(batch):
            raise ValueError("Incomplete Go OSV result")
        for (name, version), row in zip(batch, rows):
            if not isinstance(row, dict) or set(row) - {"vulns", "next_page_token"} or row.get("next_page_token"):
                raise ValueError("Incomplete or invalid Go OSV result")
            vulns = row.get("vulns", [])
            if not isinstance(vulns, list):
                raise ValueError("Invalid advisory list")
            ids = set()
            for vuln in vulns:
                if not isinstance(vuln, dict) or not isinstance(vuln.get("id"), str) or not vuln["id"]:
                    raise ValueError("Invalid advisory ID")
                ids.add(vuln["id"])
            if ids:
                findings.append({"name": name, "version": version, "advisory_ids": sorted(ids)})
    return {"source_commit": revision, "toolchain": go_version, "main_module_not_version_scanned": main,
            "replacements": replacements, "queried_coordinates": len(packages), "findings": findings,
            "module_graph_sha256": hashlib.sha256(raw.encode()).hexdigest(),
            "query_time_utc": datetime.now(timezone.utc).isoformat(), "complete": True,
            "scope": "Resolved dependency versions and Go toolchain; not source reachability or binary provenance",
            "device_acceptance_verified": False}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("modules", type=Path)
    p.add_argument("go_version")
    p.add_argument("revision")
    p.add_argument("output", type=Path)
    args = p.parse_args()
    with args.modules.open("rb") as stream:
        raw = stream.read(16 * 1024 * 1024 + 1)
    if len(raw) > 16 * 1024 * 1024:
        raise ValueError("Module inventory too large")
    result = audit(raw.decode("utf-8"), args.go_version, args.revision)
    with args.output.open("x", encoding="utf-8") as out:
        json.dump(result, out, indent=2, sort_keys=True)
        out.write("\n")
    print("Queried Go coordinates:", result["queried_coordinates"])
    print("Coordinates with advisories:", len(result["findings"]))
    return 1 if result["findings"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
