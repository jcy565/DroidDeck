"""Original number guessing game for the local patch check."""
from configparser import ConfigParser
from pathlib import Path

root = Path(__file__).parent
strings = ConfigParser(interpolation=None)
with (root / "locales/en.ini").open(encoding="utf-8-sig") as stream:
    strings.read_file(stream)
name, target = (root / "saves/slot1").read_text().splitlines()
print(strings["Game"]["greet"].format(name=name))
for _ in range(3):
    guess = int(input())
    if guess == int(target):
        print(strings["Game"]["win"])
        break
    print("↑" if guess < int(target) else "↓")
else:
    raise SystemExit(1)
