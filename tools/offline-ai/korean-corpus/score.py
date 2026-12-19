"""Count technical failures and review errors separately on recorded and control rows."""
import csv
from pathlib import Path
import sys

from table import HERE, rows


def read(path):
    with path.open(encoding="utf-8") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def matrix(name, pairs):
    counts = {key: 0 for key in ("TP", "FP", "FN", "TN")}
    for expected, detected in pairs:
        if expected not in ("true", "false") or detected not in ("true", "false"):
            raise ValueError((expected, detected))
        counts[("T" if expected == detected else "F") + ("P" if detected == "true" else "N")] += 1
    print(name, counts)


def score(work):
    labels = read(HERE / "labels.tsv")
    for variant in ("raw", "recovered", "reference"):
        results = read(work / f"{variant}.tsv")
        if [r["key"] for r in results] != [r["key"] for r in rows()] or (
                [r["key"] for r in results] != [r["key"] for r in labels]):
            raise ValueError("Sample changed")
        reviewed = [(r, label) for r, label in zip(results, labels) if r["accepted"] == "true"]
        print(variant, "rows", len(results), "no response", sum(r["format"] == "NO_RESPONSE" for r in results),
              "format failures", sum(r["format"] not in ("OK", "NO_RESPONSE") for r in results),
              "accepted", len(reviewed), "exact matches", sum(r["exact_reference"] == "true" for r in results))
        for detector in ("english", "heading"):
            matrix(f"{variant} {detector}", (
                (label[detector] if variant != "reference" else "false", r[detector]) for r, label in reviewed))
        if variant != "reference":
            issues = [(r, label) for r, label in reviewed if label[variant] != "ok"]
            print("Accepted rows with issues", len(issues))
            print("Issues without either warning", [r["key"] for r, _ in issues
                                                     if r["english"] == r["heading"] == "false"])
    matrix("English probes only", ((r["expected"], r["detected"]) for r in read(work / "probes.tsv")))


if __name__ == "__main__":
    score(Path(sys.argv[1]))
