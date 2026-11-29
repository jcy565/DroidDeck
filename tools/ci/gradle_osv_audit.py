"""Read-only OSV advisory lookup for resolved Maven coordinates."""
import argparse
import hashlib
import json
from datetime import datetime, timezone
from pathlib import Path
import re
import urllib.request

ENDPOINT = "https://api.osv.dev/v1/querybatch"
MAX_RESPONSE = 8 * 1024 * 1024


def coordinates(report, revision):
    if (not re.fullmatch(r"[a-f0-9]{40}", revision)
            or report.get("schema") != 1
            or report.get("sourceCommit") != revision
            or report.get("trackedTreeClean") is not True
            or report.get("configuration") != "releaseRuntimeClasspath"
            or report.get("profile") != {"experimentalImageOcr": True, "experimentalLocalAi": False}):
        raise ValueError("Unexpected runtime inventory identity")
    components = report.get("components")
    if not isinstance(components, list) or not 0 < len(components) <= 2000:
        raise ValueError("Invalid component inventory")
    selected = set()
    excluded = []
    for item in components:
        if not isinstance(item, dict):
            raise ValueError("Invalid component")
        if item.get("kind") == "non-maven":
            excluded.append(item.get("id"))
            continue
        if item.get("kind") != "maven":
            raise ValueError("Unknown component kind")
        fields = [item.get(k) for k in ("group", "name", "version")]
        if any(not isinstance(v, str) or not v or len(v) > 256 or ":" in v
               or any(c.isspace() for c in v) for v in fields):
            raise ValueError("Invalid Maven coordinate")
        selected.add((":".join(fields[:2]), fields[2]))
    if not selected:
        raise ValueError("No Maven coordinates")
    return sorted(selected), excluded


def request_batch(queries):
    request = urllib.request.Request(ENDPOINT, data=json.dumps({"queries": queries}).encode(),
                                     headers={"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(request, timeout=45) as response:
        data = response.read(MAX_RESPONSE + 1)
    if len(data) > MAX_RESPONSE:
        raise ValueError("OSV response too large")
    return json.loads(data)


def audit(report, revision, query=request_batch):
    packages, excluded = coordinates(report, revision)
    findings = []
    for start in range(0, len(packages), 100):
        batch = packages[start:start + 100]
        result = query([{"package": {"ecosystem": "Maven", "name": name}, "version": version}
                        for name, version in batch])
        rows = result.get("results") if isinstance(result, dict) else None
        if not isinstance(rows, list) or len(rows) != len(batch):
            raise ValueError("Incomplete OSV result")
        for (name, version), row in zip(batch, rows):
            if not isinstance(row, dict) or set(row) - {"vulns", "next_page_token"}:
                raise ValueError("Unexpected OSV result")
            if row.get("next_page_token"):
                raise ValueError("Paginated OSV result requires further review; scan incomplete")
            vulns = row.get("vulns", [])
            if not isinstance(vulns, list):
                raise ValueError("Invalid OSV advisories")
            ids = set()
            for vuln in vulns:
                if not isinstance(vuln, dict) or not isinstance(vuln.get("id"), str) or not vuln["id"]:
                    raise ValueError("Invalid OSV advisory ID")
                ids.add(vuln["id"])
            if ids:
                findings.append({"name": name, "version": version, "advisory_ids": sorted(ids)})
    return {"source_commit": revision, "query_time_utc": datetime.now(timezone.utc).isoformat(),
            "queried_coordinates": len(packages), "excluded_non_maven": excluded,
            "findings": findings, "scope": "Known OSV Maven advisories only",
            "complete": True, "device_acceptance_verified": False}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("inventory", type=Path)
    parser.add_argument("source_revision")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    raw = args.inventory.read_bytes()
    result = audit(json.loads(raw), args.source_revision)
    result["inventory_sha256"] = hashlib.sha256(raw).hexdigest()
    with args.output.open("x", encoding="utf-8") as out:
        json.dump(result, out, indent=2, sort_keys=True)
        out.write("\n")
    print("Queried coordinates:", result["queried_coordinates"])
    print("Coordinates with advisories:", len(result["findings"]))
    return 1 if result["findings"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
