"""Load the sample's current files and build a standalone playable page."""
from configparser import ConfigParser
from pathlib import Path
import json
import sys

from table import create


def render(root):
    config = ConfigParser(interpolation=None)
    with (root / "locales/en.ini").open(encoding="utf-8-sig") as stream:
        config.read_file(stream)
    lines = {f"{group}.{k}": v for group in config.sections() for k, v in config[group].items()}
    name, coins = (root / "saves/slot1").read_text(encoding="utf-8").splitlines()
    key = (root / "controls.cfg").read_text(encoding="utf-8").strip()
    data = json.dumps(dict(lines=lines, name=name, coins=int(coins), key=key)).replace("<", r"\u003c")
    template = Path(__file__).with_name("game.html").read_text(encoding="utf-8")
    return template.replace("/*DATA*/", data)


def launch(root):
    page = root / "play.html"
    page.write_text(render(root), encoding="utf-8")
    return page.resolve().as_uri()


if __name__ == "__main__":
    directory = Path(sys.argv[1])
    if not directory.exists():
        create(directory)
    print(launch(directory))
