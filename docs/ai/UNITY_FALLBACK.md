# Optional external Unity translator (catalog 1)

The selected game's 한패 만들기 and chat patch request use supported offline tables first. A failed AI inference alone does not trigger this card. A complete scan with Unity evidence, no other detected engine and no usable direct source can show XUnity.AutoTranslator. Unknown runtime layouts get manual information only. No editor, generic installer, desktop OCR or built-in runtime translation is offered.

## Official packages

- [XUnity.AutoTranslator v5.6.4](https://github.com/bbepis/XUnity.AutoTranslator/releases/tag/v5.6.4) publishes separate BepInEx and BepInEx-IL2CPP archives. UnityRelease pins both names, lengths and SHA-256 digests. Android 10+ saves to Downloads after a tap, verifies the stored bytes before publication and never installs from a user-selected ZIP.
- [Upstream setup](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/README.md#bepinex-plugin) requires a matching BepInEx loader. IL2CPP requires BepInEx 6 IL2CPP and remains manual. An explicit Demo layout is excluded from assisted installation.
- [BepInEx v5.4.23.6](https://github.com/BepInEx/BepInEx/releases/tag/v5.4.23.6) supplies the Windows x64 loader fingerprints. DroidDeck does not install a loader or alter launch flags.
- [Upstream config location](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/src/XUnity.AutoTranslator.Plugin.BepInEx/AutoTranslatorPlugin.cs) and [settings](https://github.com/bbepis/XUnity.AutoTranslator/blob/v5.6.4/src/XUnity.AutoTranslator.Plugin.Core/Configuration/Settings.cs) determine the new Korean config. The default empty Endpoint and FallbackEndpoint require pretranslated Korean resources. The optional GoogleTranslateV2 endpoint sends game text to Google during play and requires both selection and explicit transfer approval. No game launch or service call is part of setup.

## Scope and safety

Only the selected, user-confirmed offline single-player folder is eligible. Runtime layout, x64 PE headers, pinned loader binaries and configuration, a successful startup log, empty plugin and patcher locations and bounded marker checks are required. Marker checks cannot establish that a title is offline or unprotected. Do not authorize setup if uncertain. Conflicts, symlinks, unsupported layouts or changed installation files block the operation. No existing file is replaced. The ZIP is verified before bounded in-memory reading. Only pinned DLLs and one generated config are written. No EXEs, scripts, other providers or arbitrary archive paths are extracted.

Review the proposed list and approve separately. AI 설정 → 설치한 XUnity 관리 · 제거 verifies the exact installed bytes before removal. If the game regenerates its config, automatic removal stops. Keep an independent backup before testing. This is a multi-file operation and cannot guarantee atomic recovery from a power loss.

## Validation and manual tracking

UnityFallbackTest covers runtime classification, priority, malformed downloads and allowlisted links. KoreanPatchFlowTest covers the missing-language screen. UnitySetupSmoke.kt is a host-only integration check with a synthetic game layout. Supply the verified loader ZIP, Mono ZIP and IL2CPP ZIP in that order. It reads official binaries only as data. No game binaries are distributed.

**Crying Suns** is a pending manual compatibility check. Record edition, build, runtime markers, available offline language tables, loader status, Korean font rendering, translation behavior and restoration separately. No retail or demo build, Android handset, Proton setup or provider response has been tested. A demo observation must never establish retail compatibility.
