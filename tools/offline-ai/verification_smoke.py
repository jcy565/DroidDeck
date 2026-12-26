"""Run from the repository root after the workflow's catalog size and SHA checks."""
import json
import re
import subprocess
import sys
import tempfile
from pathlib import Path

NATIVE = Path("app/src/main/cpp/offline-ai/offline_ai.cpp")
APP = Path("app/src/main/java/com/droiddeck/launcher/files/OfflineAi.kt")


def instrument(source):
    # Insert observers only in a temporary copy. Fail closed on upstream changes.
    hooks = {
        "const auto rss = current_rss();": """
        auto previous = stage_peak.load();
        while (rss > previous && !stage_peak.compare_exchange_weak(previous, rss)) {}""",
        "const int actual_context = fitted_context(context_size, n, max_output);":
            " metrics.input = n; metrics.context = actual_context; metrics.limit = max_output;",
        "for (int offset = 0; offset < n; offset += batch_size) {":
            " if (offset == 0) metrics.prefill = Timer::now();",
        "bool count_reply_complete = false;": " metrics.generation = Timer::now();",
        "if (llama_vocab_is_eog(vocab, token)) {": ' metrics.stop = "eog";',
        "char small[256];": " ++metrics.output;",
        "result.resize(cut);\n                count_reply_complete = true;": ' metrics.stop = "line";',
    }
    for anchor, addition in hooks.items():
        if source.count(anchor) != 1:
            raise ValueError(f"Review native hook {anchor!r}")
        source = source.replace(anchor, anchor + addition)
    stop = "if ((edit_probe || graphics_review) && complete_probe_object(result)) break;"
    if source.count(stop) != 1:
        raise ValueError("Review EDIT completion")
    return source.replace(stop, stop[:-6] + '{ metrics.stop = "object"; break; }')


def prompts(code):
    def literal(name):
        return json.loads(re.search(r"const val " + name + r" = (.+)", code)[1])

    name = json.loads(re.search(r'listOf\((".*?"), VERIFY_COUNT_SOURCE\)', code)[1])
    original, edit = re.search(r'val original = (".*?")\s+gate\(\).*?generate\((".*?"), original, false\)',
                               code, re.S).groups()
    data = json.loads(edit) + "\n--- Game data ---\n" + json.loads(original)
    for stage, system, text in [
        ("NAME", "TRANSLATION_SYSTEM", name),
        ("COUNT", "VERIFY_COUNT_SYSTEM", literal("VERIFY_COUNT_SOURCE")),
        ("EDIT", "VERIFY_EDIT_SYSTEM", data),
    ]:
        yield stage, ("<|im_start|>system\n" + literal(system) + "<|im_end|>\n<|im_start|>user\n"
                      + text + "<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n")


def unique(pairs):
    if len(dict(pairs)) != len(pairs):
        raise ValueError("Duplicate JSON key")
    return dict(pairs)


def validate(stage, text, prompt):
    text = text.strip()
    if stage == "EDIT":
        proposal = json.loads(text, object_pairs_hook=unique)
        if proposal != {"section": "game", "updates": {"price": "200"}}:
            raise ValueError("Expected only game.price 100 -> 200")
        original = prompt.split("--- Game data ---\n")[1].split("<|im_end|>")[0]
        value = proposal["updates"]["price"]
        proposed = original.replace("\nprice=100\n", f"\nprice={value}\n", 1)
        if original != "[game]\nprice=100\nhealth=50\n" or proposed != "[game]\nprice=200\nhealth=50\n":
            raise ValueError("Unexpected INI preview")
        return proposed
    placeholder = "{name}" if stage == "NAME" else "%d"
    rest = text.replace(placeholder, "", 1)
    if placeholder not in text or re.search(r"[%{}<>\\\x00-\x1f]|NEED_EXTERNAL_AI", rest, re.I):
        raise ValueError("Invalid placeholder or line")
    if stage == "NAME":
        match = re.search(r"게임.*시작", text)
    else:
        match = re.search(r"저장.*(?:실패|못했|못하|수 없).*%d\s*초\s*(?:뒤|후|지나).*"
                          r"(?:다시\s*(?:시도|해|저장)|재시도)(?:하세요|해\s*주세요|하십시오|주세요|보세요|해\s*보세요|해요|하기)?[.!。]?$", text)
    if not match or re.search(r"[A-Za-z0-9]|하지 마|시작할 수 없|시도할 수 없|실패하지", rest):
        raise ValueError("Korean meaning needs review")
    return text


def run(binary, model):
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        samples = dict(prompts(APP.read_text()))
        for stage, prompt in samples.items():
            (root / stage).write_text(prompt)
        result = subprocess.run([binary, model, temp], timeout=560)
        failures = []
        for stage in samples:
            try:
                text = (root / (stage + ".out")).read_text()
                print(stage, "reply", repr(text))
                print(stage, "checked", repr(validate(stage, text, samples[stage])))
            except (ValueError, OSError) as error:
                failures.append(f"{stage} {error}")
        result.check_returncode()
        if failures:
            raise SystemExit("\n".join(failures))
        print("Review Korean wording above. Host checks do not verify Android switching.")


if __name__ == "__main__":
    if sys.argv[1] == "--prepare":
        (Path(sys.argv[2]) / "observed.cpp").write_text(instrument(NATIVE.read_text()))
    else:
        run(*sys.argv[1:])
