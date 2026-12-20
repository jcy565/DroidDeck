"""Check the actual launcher's nested/output size selection without a GPU or Steam."""
import os
import subprocess
import unittest
from pathlib import Path


SESSION = Path(__file__).resolve().parents[1] / "linuxfs/overlay/usr/local/bin/droiddeck-session"


class DirectGameSizeTest(unittest.TestCase):
    def size_args(self, mode, width, height):
        source = SESSION.read_text(encoding="utf-8")
        start = source.index('  width=${DD_WIDTH:-1280}')
        args = source.index('  args=(--backend "$backend"', start)
        end = source.index("\n", args)
        script = source[start:end] + '\nprintf "%s\\n" "${args[@]}"\n'
        result = subprocess.run(
            ["bash", "-c", 'mode="$1"\n' + script, "launcher", mode],
            env={
                "PATH": os.defpath,
                "DD_WIDTH": "2560",
                "DD_HEIGHT": "1440",
                "DD_GAME_WIDTH": str(width),
                "DD_GAME_HEIGHT": str(height),
            },
            capture_output=True,
            check=True,
            text=True,
        )
        lines = result.stdout.splitlines()
        return {flag: lines[lines.index(flag) + 1] for flag in ("-W", "-H", "-w", "-h")}

    def test_direct_proton_720_and_1080_keep_output_resolution(self):
        for width, height in ((1280, 720), (1920, 1080)):
            with self.subTest(width=width, height=height):
                self.assertEqual(
                    {"-W": "2560", "-H": "1440", "-w": str(width), "-h": str(height)},
                    self.size_args("run", width, height),
                )

    def test_shared_steam_ignores_direct_game_override(self):
        self.assertEqual(
            {"-W": "2560", "-H": "1440", "-w": "2560", "-h": "1440"},
            self.size_args("steam", 1920, 1080),
        )


if __name__ == "__main__":
    unittest.main()
