import runpy
import unittest
from pathlib import Path

BIN = Path(__file__).resolve().parents[1] / "linuxfs/overlay/usr/local/bin"
MODULE = runpy.run_path(str(BIN / "droiddeck-game-env"))


class XUnityProfileEnvironmentTest(unittest.TestCase):
    def test_reviewed_override_reaches_only_selected_game_and_coexists_with_engine_fix(self):
        config = {"version": 1, "shared": {"MESA_SHADER_CACHE_DISABLE": "false"},
                  "games": {"42": {"WINEDLLOVERRIDES": "winhttp.dll=n,b"},
                            "43": {"WINEDLLOVERRIDES": "dinput8=n,b"}}}
        selected = MODULE["apply_config"]({}, config, "42", {"WINEDLLOVERRIDES": "mscoree=n,b"})
        self.assertEqual(selected["WINEDLLOVERRIDES"], "mscoree=n,b;winhttp.dll=n,b")
        self.assertEqual(MODULE["apply_config"]({}, config, "43")["WINEDLLOVERRIDES"], "dinput8=n,b")
        self.assertNotIn("WINEDLLOVERRIDES", MODULE["apply_config"]({}, config, "44"))
        del config["games"]["42"]["WINEDLLOVERRIDES"]
        self.assertNotIn("WINEDLLOVERRIDES", MODULE["apply_config"]({}, config, "42"))
