# Development checks after Preview 42

Base b6c0953ec354e6b15228b165f665b62d47080a63 on dot-after42-combined-graphics-hanpa. No release changes.

## Selected game → AI → 게임 최적화

Original Windows Quake III Arena, Steam 2200. The fixture in ArenaBundleTest is synthetic and follows the generated config format documented in ArenaGraphics at id Software revision dbe4ddb10315479fc00086f08e25d968b4b43c49. No game binary is included. The combined review requires an explicit fixed direct Proton 720p or 1080p profile and a valid writable baseq3/q3config.cfg without autoexec.cfg. Review the cvar differences and launcher size together. Only a goal changing both is offered. Renderer and shared GPU settings remain untouched.

A private journal binds the selected installation and preserves the original bytes and launch size. The app checks the approved state again under the stopped-session and store locks. It verifies file contents, the private profile and guest size on publication. If publication fails, it attempts compensating writes. Process interruption can leave a partial change until the user returns to the combined restore review. Conflicting edits block restoration. Test recovery before launching the game. Check the actual renderer and engine-written config after exit on authorized hardware. No FPS measurements.

Witcher 3 Steam 292030 has no verified in-game adapter here. Require separate authorized fixtures for 4.04 DX11 and Remastered 5.x, reliable version and executable identification, evidence of the active prefix/config and exact changes made through each game's graphics menu, plus relaunch and restore checks. Do not infer one version from the other.

## Selected game → AI → 한패 만들기

Inspect up to 64 parsed candidates from the bounded folder scan. Menu/dialogue paths or two matching keys within the first 32 rows provide positive evidence. At most four entries and an example path or exclusively example keys mark a possible sample. The review list retains these candidates. Use 기존 한패 검토 · 가져오기 to inspect them. With no clear English locale, an example alone cannot override stronger dialogue evidence. The neighboring combat-label hint stays within the same key group and does not send nearby text to a provider.

Remaining checks include KoreanPatchFlowTest on Android CI, device navigation and restart recovery, engine acceptance of the applied settings, and bilingual review of real dialogue. Fixture translations exercise extraction and preservation only.

## Recovery and contextual retry

On the selected Arena AI panel, an interrupted two-store operation now shows a recovery notice. Reopen 게임 최적화 and review the original settings before approving restore. The app independently attempts both compensations and retains the pending journal when either fails. A missing, externally edited or mismatched file still blocks automatic writes. The notice does not intercept external launches. Transaction revisions prevent an old restore approval being reused after another identical apply.

For the fixed ambiguous combat and ammunition phrases, automatic drafting and offline review now separate translations by context inferred from neighboring labels within a group. Only the current entry is sent for inference. Removed rows remain in the project and cannot seed batch retries. The test fixture includes a combat and dialogue use of Charge, existing Korean, tags, a name placeholder, a rejected printf substitution and a successful retry. This tests routing and preservation with synthetic translations.

## Post-44 combined balanced review

Steam 2200 requires the matching launch ID. The additional balanced plan requires both the direct Proton profile and the original game's custom 16:9 window to be 1920×1080 (r_mode -1, r_fullscreen 0, r_customaspect 1.777–1.779). It proposes 1280×720 for both, r_picmip 1, cg_shadows 0 and r_dynamiclight 1. The graphics-only balanced preset keeps its previous sizing behavior. The combined operation uses the existing journal and compensating rollback across the two stores. Interrupted writes can still require explicit recovery. Synthetic fixtures verify the settings, not the resulting display or frame rate.
