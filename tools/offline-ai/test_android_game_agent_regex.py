"""Check the JSON command patterns with ICU, not only the host JDK regex engine."""
import ctypes
from ctypes.util import find_library
from pathlib import Path
import re
import unittest


REPO = Path(__file__).resolve().parents[2]
AGENT = REPO / "app/src/main/java/com/droiddeck/launcher/files/GameAgent.kt"


class AndroidGameAgentRegexTest(unittest.TestCase):
    def test_both_patterns_compile_in_icu_and_keep_their_json_boundary(self):
        soname = find_library("icui18n")
        if not soname:
            self.skipTest("system ICU is unavailable")
        icu = ctypes.CDLL(soname)
        suffix = re.search(r"\.so\.(\d+)", soname)

        def api(name):
            return getattr(icu, name + "_" + suffix[1]) if suffix else getattr(icu, name)

        compile_ = api("uregex_open")
        compile_.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.c_uint32,
                             ctypes.c_void_p, ctypes.POINTER(ctypes.c_int32)]
        compile_.restype = ctypes.c_void_p
        close = api("uregex_close")
        close.argtypes = [ctypes.c_void_p]
        set_text = api("uregex_setText")
        set_text.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_int32, ctypes.POINTER(ctypes.c_int32)]
        matches = api("uregex_matches")
        matches.argtypes = [ctypes.c_void_p, ctypes.c_int32, ctypes.POINTER(ctypes.c_int32)]
        matches.restype = ctypes.c_int8
        source = AGENT.read_text(encoding="utf-8")
        examples = {"schema": '{"tool":"read_text","id":1}',
                    "search": '{"tool":"search_files","query":"한글 patch"}'}
        for name, valid in examples.items():
            pattern = re.search(rf'private val {name} = Regex\("""([^\n]+)"""\)', source)
            self.assertIsNotNone(pattern, name)
            encoded = pattern[1].encode("utf-16-le")
            error = ctypes.c_int32()
            regex = compile_(encoded, len(encoded) // 2, 0, None, ctypes.byref(error))
            self.assertTrue(regex and error.value <= 0, (name, error.value))
            try:
                for body, expected in ((valid, True), (valid[:-1], False),
                                       (valid[:-1] + ',"extra":1}', False), (valid + ' trailing', False)):
                    data = body.encode("utf-16-le")
                    set_text(regex, data, len(data) // 2, ctypes.byref(error))
                    self.assertEqual(bool(matches(regex, 0, ctypes.byref(error))), expected)
                    self.assertLessEqual(error.value, 0)
            finally:
                close(regex)


if __name__ == "__main__":
    unittest.main()
