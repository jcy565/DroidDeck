import unittest
from compare_official_apk import provider_authorities


class ProviderAuthorityTests(unittest.TestCase):
    def test_multiple_authorities_are_compared_individually(self):
        official = provider_authorities([("authorities", "example.official;example.shared")])
        assistant = provider_authorities([("authorities", "example.ai;example.shared")])
        self.assertEqual(set(official) & set(assistant), {"example.shared"})

    def test_disjoint_and_single_authorities(self):
        self.assertEqual(provider_authorities([("authorities", "example.ai.logs"),
            ("authorities", "example.ai.agent;example.ai.documents"),
            ("taskAffinity", "example.ai.task")]),
            ["example.ai.agent", "example.ai.documents", "example.ai.logs"])

    def test_malformed_or_duplicate_authorities_are_rejected(self):
        for values in ([""], ["a;"], [";a"], ["a;;b"], ["a; b"], ["a\tb"],
                       ["a;a"], ["a;b", "b;c"]):
            with self.subTest(values=values), self.assertRaises(ValueError):
                provider_authorities([("authorities", v) for v in values])


if __name__ == "__main__":
    unittest.main()
