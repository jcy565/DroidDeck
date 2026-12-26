import hashlib
import unittest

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
