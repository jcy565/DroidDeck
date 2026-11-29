import json
import unittest
from go_osv_audit import audit

REV = "a" * 40
VERSION = "go1.27.1"


def graph(*extra):
    return "\n".join(json.dumps(x) for x in (
        {"Path": "example.org/main", "Main": True},
        {"Path": "example.org/lib", "Version": "v1.2.3"}, *extra))


class GoAuditTests(unittest.TestCase):
    def test_toolchain_and_module_queries(self):
        def query(q):
            self.assertEqual({x["package"]["name"] for x in q},
                             {"stdlib", "toolchain", "example.org/lib"})
            return {"results": [{} for _ in q]}
        result = audit(graph(), VERSION, REV, query)
        self.assertEqual(result["queried_coordinates"], 3)
        self.assertEqual(result["main_module_not_version_scanned"], ["example.org/main"])
        self.assertFalse(result["device_acceptance_verified"])

    def test_versioned_replacement_included(self):
        result = audit(graph({"Path": "example.org/other", "Version": "v2.0.0",
                              "Replace": {"Path": "example.org/fork", "Version": "v2.0.1"}}),
                       VERSION, REV, lambda q: {"results": [{"vulns": [{"id": "TEST-1"}]} for _ in q]})
        self.assertEqual(result["queried_coordinates"], 5)
        self.assertEqual(len(result["findings"]), 5)

    def test_local_replacement_fails_closed(self):
        with self.assertRaises(ValueError):
            audit(graph({"Path": "example.org/other", "Version": "v1.0.0",
                         "Replace": {"Path": "../local"}}), VERSION, REV,
                  lambda q: self.fail("Unexpected query"))

    def test_incomplete_response_fails_closed(self):
        for response in ({"results": []}, {"results": [{"next_page_token": "x"}, {}, {}]},
                         {"results": [{"error": "failed"}, {}, {}]}):
            with self.subTest(response=response), self.assertRaises(ValueError):
                audit(graph(), VERSION, REV, lambda q: response)
