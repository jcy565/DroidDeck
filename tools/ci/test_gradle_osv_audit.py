import unittest
from gradle_osv_audit import audit

REV = "a" * 40


def inventory():
    return {"schema": 1, "sourceCommit": REV, "trackedTreeClean": True,
            "configuration": "releaseRuntimeClasspath",
            "profile": {"experimentalImageOcr": True, "experimentalLocalAi": False},
            "components": [{"kind": "maven", "group": "example", "name": "lib", "version": "1.0"},
                           {"kind": "non-maven", "id": "project :app"}]}


class AuditTests(unittest.TestCase):
    def test_empty_result_and_scope(self):
        result = audit(inventory(), REV, lambda q: {"results": [{}]})
        self.assertEqual(result["queried_coordinates"], 1)
        self.assertEqual(result["findings"], [])
        self.assertEqual(result["excluded_non_maven"], ["project :app"])
        self.assertFalse(result["device_acceptance_verified"])

    def test_advisory_retained(self):
        result = audit(inventory(), REV, lambda q: {"results": [{"vulns": [{"id": "TEST-1"}]}]})
        self.assertEqual(result["findings"][0]["advisory_ids"], ["TEST-1"])

    def test_incomplete_or_invalid_response_is_not_clean(self):
        for response in ({"results": []}, {"results": [{"next_page_token": "next"}]},
                         {"results": [{"vulns": None}]}, {"results": [{"error": "failed"}]}):
            with self.subTest(response=response):
                with self.assertRaises(ValueError):
                    audit(inventory(), REV, lambda q: response)

    def test_bad_inventory_rejected_before_query(self):
        with self.assertRaises(ValueError):
            audit(inventory(), "b" * 40, lambda q: self.fail("Unexpected query"))
