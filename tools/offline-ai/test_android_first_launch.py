"""Exercise launch checks with a synthetic adb; no device is involved."""
import os
from pathlib import Path
import struct
import subprocess
import tempfile
import unittest

SMOKE = Path(__file__).with_name("android-first-launch-smoke.sh")
ADB = r"""#!/usr/bin/env bash
set -eu
if [[ "$1" == devices ]]; then echo 'emulator-5554 device'; exit; fi
[[ "$1 $2" == '-s emulator-5554' ]]; shift 2
case "$*" in
  'get-state') echo device ;;
  'shell getprop ro.kernel.qemu'|'shell getprop sys.boot_completed') echo 1 ;;
  'shell getprop ro.build.version.sdk') echo 35 ;;
  'shell getprop ro.product.cpu.abilist') echo 'x86_64,arm64-v8a' ;;
  'shell pm list packages com.droiddeck.launcher.ai') echo 'package:com.example.other' ;;
  'install '*) touch "$STATE.installed"; echo 'Success' ;;
  'shell cmd package resolve-activity '*) echo 'com.droiddeck.launcher.ai/.MainActivity' ;;
  'shell pidof system_server') echo 42 ;;
  'shell input keyevent 82'|'shell uiautomator dump '*) true ;;
  'shell am start -W -n '*) echo 'Status: ok' ;;
  'shell dumpsys -t 5 activity activities'|'shell dumpsys activity activities') echo 'topResumedActivity=com.droiddeck.launcher.ai/.FrontEndActivity' ;;
  'shell ps -A -o PID,NAME')
    printf 'PID NAME\n'
    if [[ ! -e "$STATE.installed" ]]; then
      if [[ "$MODE" == baseline ]]; then echo 'fixture guest unavailable before install' >&2; exit 1; fi
      echo '42 system_server'; exit
    fi
    if [[ "$MODE" == retry ]] && [[ ! -e "$STATE" ]]; then touch "$STATE"; echo 'fixture transport failure' >&2; exit 1; fi
    if [[ "$MODE" == wrong ]]; then echo '123 com.droiddeck.launcher.ai:offline_ai'; else echo '123 com.droiddeck.launcher.ai'; fi ;;
  'shell dumpsys window') echo 'mCurrentFocus=com.droiddeck.launcher.ai/.FrontEndActivity' ;;
  'shell dumpsys SurfaceFlinger --list') echo 'com.droiddeck.launcher.ai/.FrontEndActivity' ;;
  'exec-out screencap -p') cat "$PNG" ;;
  'shell cat /sdcard/dd-window.xml') echo '<node package="com.droiddeck.launcher.ai"/>' ;;
  'logcat '*) true ;;
  *) echo "Unrecognized fixture command: $*" >&2; exit 90 ;;
esac
"""


class AndroidFirstLaunchTest(unittest.TestCase):
    def run_smoke(self, mode):
        with tempfile.TemporaryDirectory() as dirname:
            root = Path(dirname)
            for name, content in (("adb", ADB), ("sleep", "#!/bin/sh\nexit 0\n")):
                binary = root / name
                binary.write_text(content)
                binary.chmod(0o755)
            png = root / "screen.png"
            png.write_bytes(b"\x89PNG\r\n\x1a\n\x00\x00\x00\x0dIHDR" + struct.pack(">II", 320, 640) + b"x" * 1200)
            apk = root / "dummy.apk"
            apk.write_bytes(b"not a real APK")
            env = dict(os.environ, PATH=f'{root}:{os.environ["PATH"]}', PNG=str(png), STATE=str(root / "retry"), MODE=mode)
            return subprocess.run(["bash", str(SMOKE), str(apk), "emulator-5554"],
                                  capture_output=True, text=True, env=env, timeout=10)

    def test_exact_foreground_process_passes(self):
        result = self.run_smoke("ok")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("DROIDDECK_FIRST_LAUNCH_SMOKE_PASSED", result.stdout)

    def test_broken_baseline_stops_before_install(self):
        result = self.run_smoke("baseline")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("no APK was installed", result.stderr)
        self.assertNotIn("Success", result.stdout)

    def test_worker_process_cannot_stand_in_for_main(self):
        result = self.run_smoke("wrong")
        self.assertNotEqual(0, result.returncode)
        self.assertIn("DroidDeck main process not present", result.stderr)
        self.assertNotIn("DROIDDECK_FIRST_LAUNCH_SMOKE_PASSED", result.stdout)

    def test_retry_snapshot_when_adb_is_connected(self):
        result = self.run_smoke("retry")
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn("retrying the failed process snapshot once", result.stderr)


if __name__ == "__main__":
    unittest.main()
