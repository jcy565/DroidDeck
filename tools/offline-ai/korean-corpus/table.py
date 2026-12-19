"""Build the sample INI without checking CRLF or BOM into a source file."""
import csv
from pathlib import Path

HERE = Path(__file__).resolve().parent
RESOURCES = HERE.parents[2] / "app/src/test/resources/korean/ferry"


def rows():
    with (RESOURCES / "lines.tsv").open(encoding="utf-8") as stream:
        return list(csv.DictReader(stream, delimiter="\t"))


def ini(values):
    lines = ["; Night Ferry"]
    section = None
    for row in rows():
        group, key = row["key"].split(".")
        if group != section:
            lines.append(f"[{group}]")
            section = group
        lines.append(f'{key} = {values.get(row["key"], row["english"])}')
    return ("\r\n".join(lines) + "\r\n").encode("utf-8-sig")


def create(root):
    (root / "locales").mkdir(parents=True)
    (root / "saves").mkdir()
    (root / "locales/en.ini").write_bytes(ini({}))
    (root / "saves/slot1").write_bytes(b"Mina\n7\n")
    (root / "controls.cfg").write_bytes(b"Tab\r\n")
