# Per-game graphics acceptance

Open the selected game's AI tab and choose 게임 최적화. The Run tab (GameDetail.LaunchTab → LaunchSettings) remains the manual profile editor. Each review approves one scope and one settings store independently. A restore replaces further proposals for that setting until undone. Device suggestions use Android low-RAM status and display pixels, filtered to available changes. They are preferences, with no benchmark or GPU capability inference.

* For a direct Proton Steam ID, compare fixed 720p and 1080p. Verify SessionService passes NoSteamLaunch.resolution as DD_GAME_WIDTH and DD_GAME_HEIGHT, gamescope changes -w/-h only and output -W/-H stays unchanged. Confirm the actual game's render size separately. Repeat with shared Steam and inherited sizing excluded.
* With explicit per-game DXVK filtering, compare 4× from higher values, 8× from 2/4/16 and 16× from lower values. Verify D3D9 and D3D11, unchanged LOD, defaults and another ID after apply, restart and restore. Exercise a stale profile, running session and interrupted save.
* Original Windows Quake III Arena (2200) is covered by synthetic generated baseq3/q3config.cfg only. Verify on an authorized game installation. Balanced keeps size and uses picmip 1, shadows off and dynamic lights on. Quality requests picmip 0, simple shadows and dynamic lights, raising only a verified windowed 720p custom mode to 1080p. Check for engine rewrites after exit. An edited file must block stale restore. Compare original bytes and saves.
* Run GraphicsGoalTest and KoreanPatchFlowTest on Android CI. Test narrow screens, controller scrolling, cancellation and restoration across app restart. Record device, driver, scene, warmup and repeatable frame timings before publishing any FPS comparison.

## Renderer write gate

SessionService configures guest VK_ICD_FILENAMES and a shared vkbridge socket. BwrapSpawner binds staged libraries, writes ICD JSON and sets VK_DRIVER_FILES and VK_ICD_FILENAMES for the environment. A saved game preference alone cannot establish isolation.

Before enabling writes, record baseline ICD hashes, mounts, Vulkan device, renderer, Wayland and bridge endpoints for the launcher and two game profiles. Prove a private staged directory and child-only environment for game A under direct Proton. Verify A loads its selected driver while Steam, compositor, bridge and game B retain baseline values. Exercise native Wayland and vkbridge separately. Force staging failure, failed launch, crash and restart. Require cleanup and identical baseline hashes, mounts and environment on B's next launch and after rollback. Keep shared or unverified paths read-only.
