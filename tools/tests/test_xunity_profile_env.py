import runpy
import unittest
from pathlib import Path

BIN = Path(__file__).resolve().parents[1] / "linuxfs/overlay/usr/local/bin"
MODULE = runpy.run_path(str(BIN / "droiddeck-game-env"))
APPLY = MODULE["apply_config"]
KEY = "WINEDLLOVERRIDES"
FLAG = "DROIDDECK_XUNITY_LOADER"


class XUnityProfileEnvironmentTest(unittest.TestCase):
    def test_reviewed_override_reaches_only_selected_game_and_coexists_with_engine_fix(self):
        config = {"version": 1, "shared": {"MESA_SHADER_CACHE_DISABLE": "false"},
                  "games": {"42": {KEY: "winhttp.dll=n,b"},
                            "43": {KEY: "dinput8=n,b"}}}
        selected = APPLY({}, config, "42", {KEY: "mscoree=n,b"})
        self.assertEqual(selected[KEY], "mscoree=n,b;winhttp.dll=n,b")
        self.assertEqual(APPLY({}, config, "43")[KEY], "dinput8=n,b")
        self.assertNotIn(KEY, APPLY({}, config, "44"))
        del config["games"]["42"][KEY]
        self.assertNotIn(KEY, APPLY({}, config, "42"))

    def test_new_flag_preserves_inherited_game_and_engine_rules_without_cross_game_changes(self):
        config = {"version": 1, "shared": {KEY: "dinput8=n,b"},
                  "games": {"42": {FLAG: "1"}, "43": {KEY: "dxgi=b"}}}
        selected = APPLY({}, config, "42", {KEY: "mscoree=n,b"})
        self.assertEqual(selected[KEY], "dinput8=n,b;mscoree=n,b;winhttp.dll=n,b")
        self.assertNotIn(FLAG, selected)
        self.assertEqual(APPLY({}, config, "43")[KEY], "dxgi=b")
        self.assertEqual(APPLY({}, config, "44")[KEY], "dinput8=n,b")
        config["games"]["42"][KEY] = "dxgi=b"
        self.assertEqual(APPLY({}, config, "42", {KEY: "mscoree=n,b"})[KEY],
                         "mscoree=n,b;dxgi=b;winhttp.dll=n,b")
        del config["games"]["42"][FLAG]
        self.assertEqual(APPLY({}, config, "42")[KEY], "dxgi=b")
        self.assertEqual(config["shared"][KEY], "dinput8=n,b")

    def test_official_winepath_fix_and_xunity_loader_coexist(self):
        config = {"version": 1, "games": {"42": {FLAG: "1", "WINEPATH": r"C:\custom"},
                                          "43": {"WINEPATH": r"C:\other"}}}
        fixes = {"WINEPATH": r"Z:\local", KEY: "mscoree=n,b"}
        selected = APPLY({}, config, "42", fixes)
        self.assertEqual(r"C:\custom;Z:\local", selected["WINEPATH"])
        self.assertEqual("mscoree=n,b;winhttp.dll=n,b", selected[KEY])
        self.assertNotIn(FLAG, selected)
        self.assertEqual(r"C:\other", APPLY({}, config, "43")["WINEPATH"])
        self.assertNotIn(KEY, APPLY({}, config, "43"))

    def test_existing_matching_rule_never_duplicated_and_conflicts_are_unchanged(self):
        config = {"version": 1, "games": {"42": {FLAG: "1"}}}
        for value in ("WINHTTP.dll=native,builtin", "winhttp=b", "*winhttp=n,b",
                      "unrecognized", "winhttp=n,b;winhttp=b"):
            with self.subTest(value=value):
                self.assertEqual(APPLY({KEY: value}, config, "42")[KEY], value)
        self.assertEqual(APPLY({KEY: "dinput8=n,b"}, config, "42")[KEY], "dinput8=n,b;winhttp.dll=n,b")
        config["games"]["42"][KEY] = None
        self.assertNotIn(KEY, APPLY({KEY: "dinput8=n,b"}, config, "42"))

    def test_flag_is_scoped_and_a_long_override_is_not_replaced(self):
        config = {"version": 1, "shared": {FLAG: "1"}}
        self.assertNotIn(KEY, APPLY({}, config, "42"))
        config["games"] = {"42": {FLAG: "1"}}
        value = "a" * 8188 + "=n,b"
        self.assertEqual(APPLY({KEY: value}, config, "42")[KEY], value)
        self.assertNotIn(FLAG, APPLY({}, config, "42"))
