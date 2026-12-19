"""Play both endings, compare rendered text and save screenshots."""
import json
from pathlib import Path
import shutil
import sys

from playwright.sync_api import sync_playwright

from game import render
from table import ini, rows


def play(root, output):
    output.mkdir()
    strings = dict(zip((r["key"] for r in rows()), sys.stdin.read().splitlines(), strict=True))
    if (root / "locales/en.ini").read_bytes() != ini(strings):
        raise ValueError("Unexpected INI bytes")
    screens = {}
    with sync_playwright() as pw:
        browser = pw.chromium.launch(executable_path=shutil.which("chromium"))
        page = browser.new_page(viewport={"width": 480, "height": 720}, offline=True)
        page.set_default_timeout(5000)
        page.set_content(render(root))

        def check(name, *keys, lit=0):
            visible = [s for s in page.locator("section:visible > :is(h1,p,button)").all_inner_texts() if s]
            expected = [strings[k].replace("{name}", "Mina").replace("{lit}", str(lit))
                        .replace("{total}", "2").replace("%s", "Tab").replace("%d", "7") for k in keys]
            if expected != visible:
                raise ValueError((name, expected, visible))
            if page.evaluate("document.body.scrollWidth > innerWidth || document.body.scrollHeight > innerHeight"):
                raise ValueError(f"Overflow on {name}")
            screens[name] = visible
            page.screenshot(path=output / f"{name}.png")

        deck = ["Deck.greet", "Deck.warning", "Deck.count", "Deck.choice", "Deck.hint"]
        check("dock", "Dock.title", "Dock.route", "Dock.board")
        page.keyboard.press("Enter")
        check("deck", *deck)
        page.locator("#light").click()
        check("grounded", "Port.fail", "Port.retry")
        page.keyboard.press("r")
        page.locator("#board").click()
        page.keyboard.press("Tab")
        page.locator("#light").click()
        check("half", *deck, lit=1)
        page.locator("#switch").click()
        page.locator("#light").click()
        check("harbor", "Port.arrive", "Port.reward", "Port.retry")
        browser.close()
    (output / "screens.json").write_text(json.dumps(screens, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(output.name, screens["harbor"])


if __name__ == "__main__":
    play(Path(sys.argv[1]), Path(sys.argv[2]))
