# OpenTTD portable graphics review

This adapter targets an already configured Windows shortcut in Added Games.
Select openttd.exe explicitly, leave the start directory at its default and
use the existing launch options field with exactly `-c openttd.cfg`. Only use
this configuration for a portable installation already using its own file.
Do not redirect a personal configuration or move saves to enable this feature.
The adapter never sets arguments, chooses a profile or creates a game config.

The evidence is the 14.1 configuration schema and launch binding, not an
executable version check. The game folder must contain the selected regular
executable and one exact openttd.cfg. A unique unsigned shortcut ID, matching
game ID, direct Proton, the matching published resolution and no detected
Steam override are required. A Steam library copy is outside this adapter.
The review in 게임 최적화 pairs the following existing values.

| Window | Drawing rate setting | Direct Proton |
| --- | --- | --- |
| 1920×1080 | 60 Hz | 1920×1080 |
| 1280×720 | 30 Hz | 1280×720 |

Only the other pair is offered before applying. After applying, only restore
is offered. Windowed mode and disabled video vsync are required. No measured
frame rate or on-device result is implied. Window sizing may be constrained by
the host. Unknown versions, mismatched modes and ambiguous inputs stay read-only.

## Evidence

- [OpenTTD 14.1 command-line arguments](https://github.com/OpenTTD/OpenTTD/blob/61342620bc4c0971b28b3578379b53d04d2f11f1/src/openttd.cpp#L575-L700)
  and [config precedence](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/fileio.cpp#L1003-L1029).
  The explicit config wins. No additional arguments such as -r are accepted.
  NoSteamLaunch.addedCommand supplies the directory, executable and options to
  tools/linuxfs/overlay/usr/local/bin/droiddeck-proton-run, which changes into
  the selected working directory.
- [Window configuration](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/table/settings/misc_settings.ini#L66-L155),
  [refresh setting](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/table/settings/gui_settings.ini#L848-L855)
  and [drawing interval](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/video/video_driver.hpp#L330-L334).
- [INI reader](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/ini_load.cpp#L191-L282)
  and [section and value serialization](https://github.com/OpenTTD/OpenTTD/blob/14.1/src/settings.cpp#L630-L757).
  Settings are restricted to explicit misc.resolution and gui.refresh_rate.
  The private journal retains an inverse patch with original mode, whole-file
  SHA-256 and root binding. Restoration reconstructs and checks the exact
  original bytes. External edits, including rewrites by the game, can block
  recovery. Pending writes allow restoration only when the inverse still
  matches. User saves, other games and shared rendering options stay untouched.
