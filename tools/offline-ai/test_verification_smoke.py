import hashlib
import unittest
import subprocess
import tempfile
from pathlib import Path

import verification_smoke as smoke


class SharedVerificationTest(unittest.TestCase):
    samples = dict(smoke.prompts(smoke.APP.read_text()))

    def test_chatml_matches_kotlin_verify_samples(self):
        # OfflineAi.verifySamples -> prompt + nanbeige43 suffix at 1ba04a97.
        self.assertEqual(list(self.samples), ["NAME", "COUNT", "EDIT"])
        self.assertEqual([hashlib.sha256(p.encode()).hexdigest() for p in self.samples.values()], [
            "851495dcefb8181a51d0c7d22f3deb2f5858a710ff5b0b9591e3d0c3dc24273c",
            "6db5cc128a7fb0a20381728970b998d5a849ec56a8f8978466b4618686f6809d",
            "edf74b2674053abc77e3a2abf743d2680941f86d59336c42fbf534c8dbdcaea3",
        ])

    def test_native_graphics_progress_budget(self):
        # The workflow copies only offline_ai.cpp. Compile its exact standalone
        # policy with injected monotonic milliseconds, without JNI or model data.
        source = smoke.NATIVE.read_text()
        begin = source.index("struct InferenceBudget {")
        end = source.index("\n};", begin) + 3
        program = """#include <atomic>
#include <cassert>
#include <chrono>
#include <cstdint>
#include <limits>
""" + source[begin:end] + """
int main() {
    InferenceBudget ordinary(false, 0);
    assert(!ordinary.loaded(0.5f, 100000));
    assert(!ordinary.observe(5, 1, 179999));
    assert(!ordinary.expired(179999) && ordinary.expired(180000));

    InferenceBudget slow(true, 0);
    assert(slow.loaded(.25f, 120000));
    assert(!slow.loaded(.25f, 130000));
    assert(!slow.loaded(.1f, 140000));
    assert(!slow.loaded(std::numeric_limits<float>::quiet_NaN(), 150000));
    assert(!slow.loaded(1.1f, 160000));
    assert(slow.observe(2, 0, 200000));
    assert(slow.observe(3, 0, 220000));
    assert(!slow.observe(3, 0, 250000));
    assert(slow.observe(4, 0, 320000));
    assert(slow.observe(4, 32, 350000));
    assert(!slow.observe(4, 32, 400000));
    assert(!slow.observe(4, 16, 410000));
    assert(slow.observe(5, 0, 440000));
    assert(slow.observe(5, 1, 520000));
    assert(!slow.observe(4, 64, 530000));
    assert(!slow.stop(false, false, 550000));
    assert(slow.stop(true, false, 550000));
    assert(slow.stop(false, true, 550000));
    assert(slow.observe(5, 2, 599999));
    assert(slow.capped(600000) && slow.expired(600000));
    assert(!slow.observe(5, 3, 600001));

    for (int phase = 1; phase <= 5; ++phase) {
        InferenceBudget stalled(true, 100);
        for (int i = 2; i <= phase; ++i) assert(stalled.observe(i, 0, 100));
        assert(!stalled.observe(phase, 0, 170000));
        assert(!stalled.expired(180099) && stalled.expired(180100));
        assert(!stalled.observe(phase, 1, 180100));
        assert(stalled.stage == phase && !stalled.capped(180100));
    }
}
"""
        with tempfile.TemporaryDirectory() as directory:
            binary = str(Path(directory) / "progress_budget")
            subprocess.run(["c++", "-std=c++17", "-x", "c++", "-", "-o", binary],
                           input=program, text=True, check=True)
            subprocess.run([binary], check=True)

    def test_native_hook_drift_fails(self):
        source = smoke.NATIVE.read_text()
        smoke.instrument(source)
        with self.assertRaises(ValueError):
            smoke.instrument(source.replace("char small[256];", ""))

    def test_meaning_and_variables(self):
        for stage, valid, invalid in [
            ("NAME", "게임 시작 {name}", ["게임 종료 {name}", "게임 시작", "게임 시작 {name}{name}"]),
            ("COUNT", "저장에 실패했습니다. %d초 후 다시 시도하세요.", [
                "저장 실패. %d분 후 다시 시도하세요.", "저장 실패. %d초 후 다시 시도하",
                "저장 성공. %d초 후 다시 시도하세요.", "저장 실패. %d초 후 다시 시도하세요. %d",
                "저장 실패. %s초 후 다시 시도하세요.", "저장 실패. %d초 후 다시 시도하지 마세요.",
            ]),
        ]:
            self.assertEqual(smoke.validate(stage, valid, self.samples[stage]), valid)
            for text in invalid:
                with self.subTest(text=text), self.assertRaises(ValueError):
                    smoke.validate(stage, text, self.samples[stage])

    def test_only_price_changes(self):
        valid = '{"section":"game","updates":{"price":"200"}}'
        prompt = self.samples["EDIT"]
        self.assertEqual(smoke.validate("EDIT", valid, prompt), "[game]\nprice=200\nhealth=50\n")
        for text in [valid[:-1], valid + " extra", valid.replace('"price"', '"health":"51","price"'),
                     valid.replace('"price"', '"price":"0","price"'), valid.replace('"200"', '200')]:
            with self.assertRaises(ValueError):
                smoke.validate("EDIT", text, prompt)


if __name__ == "__main__":
    unittest.main()
