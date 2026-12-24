# Optional external Unity translator (catalog 1)

The selected game's 한패 만들기 and chat patch request use supported offline tables first. A failed AI inference alone does not trigger this card. A complete scan with Unity evidence, no other detected engine and no usable direct source can show XUnity.AutoTranslator. Unknown runtime layouts get manual information only. No editor, generic installer, desktop OCR or built-in runtime translation is offered.

## Official packages

- [XUnity.AutoTranslator v5.6.4](https://github.com/bbepis/XUnity.AutoTranslator/releases/tag/v5.6.4) publishes separate BepInEx and BepInEx-IL2CPP archives. UnityRelease pins both names, lengths and SHA-256 digests. Android 10+ saves to Downloads after a tap, verifies the stored bytes before publication and never installs from a user-selected ZIP.
- [Upstream setup](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/README.md#bepinex-plugin) requires a matching BepInEx loader. IL2CPP requires BepInEx 6 IL2CPP and remains manual. An explicit Demo layout is excluded from assisted installation.
- [BepInEx v5.4.23.6](https://github.com/BepInEx/BepInEx/releases/tag/v5.4.23.6) supplies the Windows x64 loader fingerprints. For a clean folder DroidDeck installs all 22 pinned files from BepInEx_win_x64_5.4.23.6.zip. Existing loaders must already match the verified runtime files. Launch flags and Wine settings are never changed. The [official Proton instructions](https://docs.bepinex.dev/articles/advanced/proton_wine.html) describe a Wine prerequisite. Successful file verification does not prove the loader starts.
- [Upstream config location](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/src/XUnity.AutoTranslator.Plugin.BepInEx/AutoTranslatorPlugin.cs) and [settings](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/src/XUnity.AutoTranslator.Plugin.Core/Configuration/Settings.cs) determine the new Korean config. The default empty Endpoint and FallbackEndpoint require pretranslated Korean resources. The optional GoogleTranslateV2 endpoint sends game text to Google during play and requires both selection and explicit transfer approval. No game launch or service call is part of setup.

## Scope and safety

Choose 자동 설치 검토 to inspect the proposed files without downloading anything. Confirm that this is an authorized offline single-player installation without protection or online play. Marker checks alone cannot establish that. Do not approve if uncertain. 설치 승인 starts the pinned downloads and file transaction. The separate ZIP download remains optional.

The clean path checks matching Unity x64 executable, player, Mono runtime and managed assembly headers. It rejects multiple executables, loader conflicts, symlinks, protected or online markers and incomplete scans. The existing-loader path also requires matching BepInEx files, a successful startup log and empty plugin and patcher locations. Installation repeats the review after download under the session lock. It verifies both archive digests before bounded extraction, checks individual file digests, creates files exclusively and places the loader entry DLL last.

AI 설정 → 설치한 XUnity 관리 · 제거 checks the installed files before removal. A pending receipt supports cleanup after interruption when remaining files still match. Generated loader logs, cache, translation data, patcher folders and BepInEx.cfg are preserved. Changes to installed files or other unexpected contents can block automatic removal. The transaction cannot guarantee atomic recovery from power loss. Keep a separate backup.

## Validation and manual tracking

UnityFallbackTest covers runtime classification, priority, malformed downloads and allowlisted links. KoreanPatchFlowTest covers the missing-language screen. UnitySetupSmoke.kt is a host-only integration check with a synthetic game layout. Supply the verified loader ZIP, Mono ZIP and IL2CPP ZIP in that order. It reads official binaries only as data. No game binaries are distributed. This host had no ADB, emulator, KVM, Wine or Proton, and no authorized Unity test player was bundled. The synthetic headers are test data only.

**Crying Suns** is a pending manual compatibility check. Record edition, build, runtime markers, available offline language tables, loader status, Korean font rendering, translation behavior and restoration separately. No retail or demo build, Android handset, Proton setup or provider response has been tested. A demo observation must never establish retail compatibility.

## Preview 50 · Epic installation identity

GameDetail prefers StoresState's installed folder. EpicBackend uses StoreInstallRoot.folderFor under the selected library (internal linuxfs/root/Games/Stores/Epic). EpicClientLibrary imports InstallLocation and LaunchExecutable through its guest-to-host mapping. Use that selected host directory only. Recheck the installed Epic sidecar ID and root-level executable against the single Unity data directory before transfer and again before writing. Steam does not inherit Epic metadata. Never search sibling installations by display title.

Only normalize dot segments and verified Android storage prefixes. Reject parent traversal, linked descendants and mismatched registration. Recheck the original selection, write through the reviewed canonical directory, and require confirmation for Epic. Folder, access, alias and registration errors have separate codes. Fix the registration or remount storage before retrying. No signed redirect URL or path is logged.

Crying Suns names in tests are synthetic. The actual Epic binary name, runtime and reason for the reported FOLDER error remain unconfirmed. No device or retail game was used.
