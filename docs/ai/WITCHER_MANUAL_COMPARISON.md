# Witcher 3 manual settings comparison

Steam 292030 only. In the selected game's AI panel, open 게임 최적화 and choose 비교 기준 읽기 while stopped. Change one option in the game yourself, exit, reopen this panel and choose 변경 후 설정 비교. 비교 기준 지우기 clears the process-local baseline. A process restart loses it. There is no game write, automatic launch, provider request or external report.

The screen compares observed file values for one exact Steam build ID. It cannot identify Next-Gen 4.04 DX11 or Remastered 5.x from that ID, filename, directory or display title. Both version-specific adapters remain unsupported. A new file timestamp is no proof that the game launched or consumed these values. Unknown builds need manual evidence. No FPS or driver conclusions are drawn.

## Evidence boundary

* [Steam store](https://store.steampowered.com/app/292030/) identifies the title. DroidDeck's GameDetail supplies the selected Steam ID, installation and Proton prefix. Library.steamLibraries and Library.compatdataDirs enumerate active client roots. The probe checks the single installed AppState manifest, exact installation folder, numeric build, stopped session and a unique matching 292030/pfx. It refuses competing roots and settings files, redirects, unreadable or oversized input, duplicate fields, future or stale comparison times and changed key sets.
* [NVIDIA's Witcher 3 graphics guide](https://www.nvidia.com/en-us/geforce/news/the-witcher-3-wild-hunt-graphics-performance-and-tweaking-guide/) documents Documents/The Witcher 3/user.settings and the six numeric fields read here. Rendering includes GrassDensity, TextureMemoryBudget, TextureMipBias and CascadeShadowDistanceScale0. Rendering/SpeedTree includes FoliageDistanceScale and GrassDistanceScale. This historical guide establishes names only. The narrow steamuser/Documents path follows the Proton layout already used in TelemetryOutput. Alternate Windows profiles and redirected Documents are unsupported.
* Only the installation identity digest, build, timestamp and allowlisted numeric fields survive in memory. Synthetic fixtures exercise discovery, comparison and error paths. Before enabling optimization require separately verified version metadata, active renderer, authorized menu-change samples and a launch/restore check on each supported version.

## Post-45 comparison guards

Only the steamuser directory and an optional real Public directory are accepted under drive_c/users. Any additional entry, including a redirect, blocks comparison without reading other profiles. The presence of dx12user.settings is a reason to stop, even when user.settings also exists. Neither file proves the renderer. A failed snapshot or a changed installation, build or set of measured keys clears the in-memory baseline. Reverting the build number cannot resurrect it. An unchanged timestamp still allows a later comparison after saving.

The reversible launch profile remains independent. Quake III's journal requires a known writable file, documented value targets, and a verified launch scope. These conditions remain unproven for both Witcher editions. No Witcher game write or combined rollback is exposed.
