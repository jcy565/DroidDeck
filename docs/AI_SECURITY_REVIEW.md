# 보안 검토

c9abc2f 소스를 기준으로 릴리스 applicationId가 공식 앱과 같다. provider authority와 일부 taskAffinity는 applicationId를 사용한다. 앱 전용 경로 외에도 Download/DroidDeck/Saves, 공개 로그 폴더, Pictures/DroidDeck을 사용한다. LogMigration은 기존 로그를 옮기고 원본을 삭제할 수 있다.

Gradle과 CI는 공개 AOSP 테스트 키로 서명한다. 개인 배포용 비공개 서명 키가 필요하다. 설치 차단 원인은 미확인이다. 시스템 경고·Play Protect를 유지한다.

경로 및 APK 인벤토리, 네이티브 입력 해시 기록이 존재한다. APK 해시 목록은 악성 동작 부재를 증명하지 않는다. 백업은 길이와 적용 파일 해시를 검사하지만 원본 백업 본문의 독립 체크섬, 외부 프로세스와의 원자적 비교·교체, 모든 파일 메타데이터의 보존은 인계 시점 미검증이다.

다음 검토 대상은 공식·개발 APK의 병합 Manifest, 권한, exported 구성요소, 인증서, 네이티브 변경, 실제 공유 쓰기 경로와 업데이트 경로이다.

신규 백업은 원본 바이트의 SHA-256을 보관하고, 같은 길이의 손상도 복원 전에 거부한다. 이전 형식은 기존 길이 검증 방식으로 읽는다. 일반 파일의 POSIX 권한은 호스트 JVM에서 적용·복원 왕복 검증했다. 서명 진위, ACL, 외부 프로세스와의 경쟁 조건은 검증 범위 밖이다. 개발판에서도 명시적으로 선택한 공유 게임 파일은 다른 앱과 공유될 수 있다. 별도로 복사한 게임 설정에서 먼저 검증한다.

## APK 실물 비교

공식 0.7.1 표준 APK의 SHA-256은 179ab8b4dc8f9223b70a1e4287c55a090b36ee376242186a60211100158462f1이며 공식 릴리스 메타데이터와 일치했다. apksigner로 확인한 공식 인증서 SHA-256은 b241ea7d77822d39b89d3227e06f3ecf62adec6cbfd38ad06196787991b5d3f0이다. 이전 개발 APK(app-release(1).apk, 해시 45d9d383d11640026b706bc536ecea7d4408c4abeee2e9c42f951b6629bb9b28)는 공개 테스트 인증서 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc로 서명됐다. 두 파일의 aapt 권한 출력과 설치 ID는 동일했다. 네이티브 .so 파일은 양쪽 모두 35개이며 같은 경로의 14개는 해시가 달랐다. 재빌드·도구 체인 차이와 실제 실행 동작의 원인은 추가 비교가 필요하다.

기존 경로 감사 산출물은 5bd5d89에서 5,907개 소스 줄을 찾았다. APK 인벤토리는 ffe7cf4의 602개 항목이며 APK 해시는 709f02508586801f246fc1399643a7e91ae8cbf66a44a77c5a42054c07be8289이다. 위의 이전 개발 APK와도 별개의 빌드다.

## 독립 릴리스 서명

CI APK는 공개 테스트 키로 서명한 시험용이다. 소유자 전용 키는 본인이 관리하고 안전한 곳에 백업한다. Android 터미널에서 aapt, apksigner, keytool을 사용할 수 있다면 아래처럼 별도 키로 서명한다. 최초 키 생성은 한 번만 필요하다. 비밀번호는 도구의 비공개 입력창에 입력한다. 키 파일은 Git 작업 폴더 밖에 둔다.

```bash
umask 077
keytool -genkeypair -storetype PKCS12 -keystore ~/droiddeck-ai.p12 -alias droiddeck-ai -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=DroidDeck AI"
# Historical command superseded by the six-argument release guard below.
```

업데이트는 동일한 개인 키로 서명한다. 테스트 APK와 개인 서명 APK의 인증서는 다르므로 장기 사용할 기기에서는 처음부터 개인 서명 APK로 설치한다. Android가 차단하면 경고 문구를 확인하고 중단한다.

이전 개발 APK에서 변경된 네이티브 14개의 ELF DT_NEEDED 목록도 대조했다. 런타임 라이브러리 이름의 추가·삭제는 없었다. 이는 기계어 수준 동작 검증과 구분한다. 공식 최신 main과 시험 병합한 결과와 검사 대상은 AI_DEVELOPMENT_STATUS.md에 기록했다.

## Hybrid AI branch security follow-up

Current applicationId is com.droiddeck.launcher.ai, independent from the official app; Gradle still signs CI artifacts with public testkey. OfficialUpdatePolicy isolates the AI package and dot-suffixed variants; AppUpdates blocks upstream APK offers and SelfInstaller refuses official download and install before disk/network/session work. Reading upstream release metadata remains possible. This is collision protection, not a bypass of Android security or proof of safe APK contents. Separate signing key, verified release provenance, clean install/update tests, and review of shared storage and native libraries remain mandatory. Android installation warning text has not been confirmed. Do not delete official app or disable Play Protect. Previous APK test-key detection is evidence, not proof of the cause.

## Independent APK signing guard

The release helper now requires an independently reviewed input APK SHA-256 and the expected independent release certificate SHA-256, in addition to the existing owner-managed key and alias. The older four-argument invocation is no longer supported. It snapshots the input, checks the package identity and exactly one expected test certificate, refuses the official or public test certificate as the release identity, verifies the output package and exact expected release certificate, compares all non-signature ZIP file contents, and publishes atomically without overwriting. No secret or password argument. Requires Bash, GNU coreutils (including hard-link support), Python and real Android build-tools. The approved hash must come from a reviewed, trusted build, not just an arbitrary downloaded APK. This is a release integrity guard, not malware detection or a way to bypass Android/Play Protect. Real key, real APK signing and device installation remain unverified. Host tests use simulated Android tools and synthetic ZIPs; four unittest methods passed (including 5 invalid digest/certificate cases, 9 tool/payload failure cases, existing and dangling-symlink output checks). CI still uses a public test key; do not distribute it as production.


## Device-block follow-up: permission purpose and privacy review (2026-11-28 KST)

Reviewed source at fc57f72eca36b3930177bc521b752dfeca230044 (build 46139567549), not the merged APK manifest or runtime behavior. Findings:

- `update/OfficialUpdatePolicy.kt` and `update/SelfInstaller.kt`: the independent app rejects official APK download/installation before performing the operation. The manifest still declares package install/delete requests; the broader call graph and actual package-delete purpose are not yet verified. Review least privilege and whether these capabilities have a valid independent-app requirement.
- `input/HomeButtonService.kt`, `res/xml/home_button_service.xml`, `input/BottomScreenGuests.kt`: accessibility supports controller/home shortcuts and external-display window state. Window-content access is declared and window metadata is read. Review consent, scope, active session boundaries, absence of sensitive content collection, and lifecycle cleanup. No conclusion about classifier rules or malware status.
- `files/StorageRoots.kt`, `storage/StorageScan.kt`: the file manager enumerates storage roots and measures game/library data. Review explicit user-selected scope, writes, traversal and symlink boundaries, and protection of unrelated personal files and official saves.
- `handtracking/HandCamera.kt`, `handtracking/TrackingCameras.kt`, `handtracking/HandCameraRecorder.kt`: camera supports hand tracking; diagnostic recording is gated by a local flag and writes frame metadata and optional JPEGs into app cache. Review opt-in, visibility, retention, access and cleanup of recorded images. Microphone purpose and complete runtime consent flow are not yet verified.
- These are source-level observations, not verified device behavior. No proof of malware or false positive. No executable code, manifest, signing identity or APK changed to evade security detection. Quarantine the rejected artifact and seek official security-provider review; do not retry or bypass the block. Next: inventory actual dependencies, compare versions against published advisories and audit build provenance, then remediate substantiated defects with regression tests. Release remains blocked pending safety review and normal platform acceptance.

## Review candidate 1340f092

The independent launcher no longer offers direct Android app removal. Its App info menu opens the selected app's system settings. The manifest merger removes both package-management permission requests, including declarations contributed by dependencies. The update downloader and installer already checked the independent-app policy. The permission probe and settings-intent factory now check it too.

The hand-tracking diagnostic recorder previously accepted a persistent private flag in release builds. Its startup now requires a debug build and a regular flag file before creating a recording directory, trace flag, JPEG, or frame metadata. This change covers the diagnostic recorder. Normal hand tracking still uses camera input.

The session microphone preference defaults to off in SessionPrefs. SessionService checks the preference and Android permission. FrontEndActivity also checks the saved preference when requesting permissions at startup. WowChat has a separate user-triggered voice-input permission path. Real-device consent, lifecycle, and native audio handling still need review.

StorageScan uses lstat when walking sizes. FileOps.delete checks directory links before descending. These checks alone do not establish containment for every shared-storage write. The accessibility window watcher is restricted to supported dual-screen models and SDK versions. It reads window package names and logs changes to the current external-display holders. Device behavior, retention and scope are still under review.

The device-blocked fc57f72 build remains on hold. The owner signing helper rejects its reviewed SHA-256 before starting signing. The new candidate is for regression analysis. Platform classification and normal device acceptance remain unresolved.


### Shared file integrity follow-up (2026-11-29 KST)
Source review found that GamePatchStore compared the target bytes before its final write checkpoint, then moved the staged file without rechecking. An external edit during the checkpoint could be overwritten. The candidate now rechecks regular-file status and expected bytes after the checkpoint for both apply and restore. Added a regression covering external edits during both operations. This narrows a specific race window; it does not guarantee protection against arbitrary concurrent filesystem changes or establish full shared-storage containment. New regression and full build have not yet run. No changes to signing, platform security settings or classifier behavior; previously blocked APK remains quarantined and platform acceptance unresolved. FileOps intentionally supports links for runtime files; broader link and write scope require caller-specific review. Quota unavailable; checkpoint saved with source.


### Patch staging integrity follow-up (2026-11-29 KST)
- Prior commit 57243eb: AI game file tests run 46205785021, job 141168035323, original log JUnit 4.13.2 OK (137 tests). Independent Android source check 46205784996 still in progress at inspection. No full APK build or device acceptance.
- Source review found a similar integrity gap for the temporary replacement file: it was checked before the final checkpoint but not after it. Recheck regular-file status without following the final symlink and compare staged bytes with the reviewed bytes after the checkpoint. Added regression for both apply and restore when staged bytes change. Target and existing backup remain intact; staged file cleanup is checked. New tests not yet executed. This narrows a specific window and is not a guarantee against arbitrary concurrent file or directory mutation. Remaining shared-storage and native code audit, official provider classification review, and device approval still required. Quarantined artifact remains on hold; no signature, security settings, detection behavior or APK changed. Quota unavailable; saved checkpoint with code.


### Directory clear safety follow-up (2026-11-29 KST)
- Source review: direct FileOps.clear calls previously enumerated a symbolic-link directory, which could delete the linked target's contents; list failure also returned success. Updated clear to accept a missing entry as an existing no-op contract, reject a non-directory or final symlink using NOFOLLOW_LINKS, and report enumeration failure. Ordinary directory clearing and link preservation in copy/move are unchanged. Added two Robolectric regressions. Caller coverage, ancestor-link and concurrent directory replacement safety remain unverified; this does not claim complete filesystem containment. Tests and new full APK build not yet run. Prior staging change 78bb5cf CI runs 46205913428 and 46205913561 in progress at inspection. No changes to signing, platform protection or classifier behavior; rejected artifact remains quarantined. Quota unavailable; checkpoint saved with source.


### Targeted file manager CI follow-up (2026-11-29 KST)
- 78bb5cf: game-file JVM run 46205913428 / job 141168440830 original log OK (138 tests). Source compile runs 46205913561 and 46205784996 were still in progress at latest inspection.
- The subsequent FileOps change 2d433f6 did not match existing targeted workflow path filters. Added FileOps production/test filters to existing independent Android source-check CI and a focused testReleaseUnitTest step covering FileOpsLinksTest, FileOpsCancellationTest and FileOpsCopyTest, with the same reviewed pack inputs and standard OCR profile as its existing compile check. This is source-level test infrastructure; it does not assemble or distribute an APK. The new workflow execution and test results remain unverified, including whether the focused Gradle task can run in the existing source-check environment. Full regression and real device acceptance remain pending. Blocked APK stays on hold; no classifier, signing or platform-security change. Quota unavailable; recorded in handover.


### Native component provenance follow-up (2026-11-29 KST)
- Inspected original Android build job 141151662019 in successful review build 46200390949 (source 1340f092). Log explicitly reports `Prepared component source identity and all output hashes verified.` This establishes the existing build-time integrity check, not absence of malicious behavior, complete native SBOM, or runtime safety.
- The same job emitted a real warning: freshly built proot pack SHA-256 02ba24947844eaf494aeb2c72dae8522cf77f8377f033041dc6c5ae2c1b5b248 differs from release.env pin 5a2b7284e6357f88a14a790abd54e61effbe5f202c63b6aaba9b974c559649c3. Reviewed workflow step and current pin; the workflow explicitly warns that release builds publish the freshly built pack, while source builds retain the older downloaded pin. This is a provenance discrepancy requiring review, not evidence of tampering or the device classification cause. Do not change the trusted pin to an unexplained value. Next: independently compare pack source and output manifest, review provenance and reproduce under trusted build environment before accepting any updated pin. Keep prior APK on hold.
- Syncthing submodule checkout and its cache key contain a specific source revision; cached output integrity and complete native dependency inventory still require independent review. No executable component, build pin, APK, signing identity, or protection setting changed during this review.
- Focused file manager CI 46206113408 / job 141169074086 started successfully, source preparation completed, standard compile in progress at inspection; focused FileOps tests not yet run. Previous game file JVM 138/138 remains the last confirmed targeted result. No new APK or actual device acceptance. Quota unavailable; checkpoint saved.


### File operation regression and native provenance checkpoint (2026-11-29 KST)
- Confirmed GitHub Actions 46206113408 / compile job 141169074086 completed successfully. Original job log shows successful standard compile, targeted :app:testReleaseUnitTest for FileOpsLinksTest, FileOpsCancellationTest and FileOpsCopyTest, and optional inference compile. ARM64 SDK/license inspection step also succeeded. Individual test count was not emitted in inspected log. Earlier Android source checks 46205913561 and 46205784996 both completed successfully. Prior game-file JVM 138/138 remains verified separately. These are source/targeted checks, not a full APK or device test.
- Native provenance review: tools/packs/proot/release.env still pins SHA-256 5a2b7284e6357f88a14a790abd54e61effbe5f202c63b6aaba9b974c559649c3 and size 96643. build.yml caches the proot libraries using the component plan key; its later pack mismatch step is warning-only. The fresh pack discrepancy recorded above remains unresolved. Do not promote an unexplained digest or distribute the review APK. Compare the exact pinned and freshly produced archive manifests and independently verify source/toolchain and reproducibility first.
- Syncthing build.sh obtains Go version from the checked-out fork's gradle/libs.versions.toml, sets GOTOOLCHAIN to that version, uses NDK API 26 and records source commit time in SOURCE_DATE_EPOCH. build.yml's binary cache key includes NDK, script/TOML hashes and nested Syncthing commit, but the cache-hit path skips the build; no independent binary reproduction or full Go dependency audit was performed. Record exact source revisions, module checksums, toolchain and output SHA-256 from a trusted clean build and compare the cache result before release acceptance. These are audit gaps, not evidence of malicious behavior or cause of platform blocking.
- No executable, trusted pin, signature, protection setting or APK changed. Existing quarantine and normal security-provider acceptance requirement preserved. Remaining: native archive comparison, native/Go dependency inventory, accessibility/shared storage runtime review and full regression. Quota unavailable; checkpoint updated.


### Native archive comparison CI (2026-11-29 KST)
- Source inspection confirms tools/packs/build.sh writes sorted USTAR entries with normalized mtime/uid/gid/mode and zstd -19. Proot recipe uses tools/proot/build.sh, pin source.env and CI NDK policy; deterministic tar metadata alone does not establish identical compressed bytes or executable output. Historical pack artifact 15285802552 and component artifact 15285184014 are available with published SHA-256 values.
- Added read-only .github/workflows/ai-native-provenance-audit.yml in commit 0665c8d58c4c8cdfef3f755ee84b719ed6f0927c; remote blob eb0fe8b0a7f3f1dd16a9122379919d640178b2d5 verified. CI downloads both fixed historical ZIP artifacts, checks their exact digests and the historical proot pack digest, compares the two regular-file member hashes against the prepared archive and handoff manifest without extracting member paths. JSON report retains member metadata, source tree and recipe identity; explicitly marks old release-pin archive comparison and independent rebuild unperformed. No APK generation, no execution of archived binaries, no changes to trusted pins, classifier, signing or protection settings. Actual workflow run 46206693882 / job 141170919259 in progress; not yet passed. Next: inspect real report, locate digest-pinned original release archive, compare members, and independently reproduce with trusted pinned toolchain. Existing quarantine and normal provider acceptance remain required. Quota unavailable; checkpoint saved.


### Upstream proot reference comparison (2026-11-29 KST)
- Native audit 46206693882/job 141170919259 completed successfully; original log confirms both historical ZIP SHA-256 checks, proot pack hash and both library member hashes match the prepared-component handoff manifest. libproot.so da53599d5e6dd39e6f00416f212e38a8c890404957d0c8282a04689f05c5aff9; libproot-loader.so 1da54355333cca3fb6ee10e3b82a24df24fb230c99241ce83809bf9e240609b5. This validates handoff consistency, not independent provenance or safe runtime behavior.
- Official upstream release metadata confirms pack-proot-5a2b7284e6357f88, asset 659924777, 96643 bytes, digest equal to existing source pin, upstream build 39460148707 at 0f1b82aa26b906deddb1145421a63960579dbc5b. Compared source files at upstream producing commit and historical review build 1340f092: source.env blob identical (same proot commit and talloc checksum); build.sh differs (download handling, extra local header input, host tool checks), pack script differs; original toolchains.env path absent. These observations do not establish exact cause of archive mismatch. Updated read-only native comparison workflow in 8994ba8b73da2b30708adc2f3d0d2e1dcd9694a7 to download the exact public reference, verify full digest/size, compare both members without executing them and record differences in JSON. New push CI not yet observed in run list. Reference comparison and independent reproduction not yet verified. No trusted pin, executable, signing, detection or protection change; no APK generation. Quarantine and normal provider acceptance remain required. Quota unavailable; checkpoint saved.


### Upstream binary comparison and clean reproduction (2026-11-29 KST)
- CI 46206824349/job 141171315249 completed successfully; original logs confirm official asset SHA-256 and size, historical ZIP digests and handoff consistency. The upstream reference and review-build archive have identical normalized member metadata (mtime/uid/gid/mode), but both native member digests differ. libproot.so: reference 242512 bytes SHA-256 eaad68fbd535c9ec3718ce7ff9d782e52787027d4f85e198d16f24b222660ce4, review 246832 bytes da53599d5e6dd39e6f00416f212e38a8c890404957d0c8282a04689f05c5aff9. Loader: both 18136 bytes, reference cbdef0e652c2b78af25d867e1719fdebbb0915e25aae2dd35b3b5c1835f6b551, review 1da54355333cca3fb6ee10e3b82a24df24fb230c99241ce83809bf9e240609b5. Pack sizes 96643 vs 98642. Report artifact 15287504514, ZIP SHA-256 8d839dd1156e5b090ed99458eeafbb67fbad07ca7acf0f02390c1b3c1b4d4beb (reported by CI, not independently downloaded). Thus the discrepancy includes binary bytes, not just archive metadata; cause and runtime safety remain unproven.
- Source directory comparison confirms identical upstream source.env pin but changed local build script, patch tree, and other local inputs. Original historical component job 141151112790 log explicitly shows cache hit for proot-v2-b7d61870e6b3e86f807071ce44e4e8a52babffb8e8c8eef2ca32d6be6850906c and NDK 30.0.16248370. The historical handoff audit does not establish clean-build reproducibility.
- Added read-only .github/workflows/ai-proot-reproduction.yml (9bca077af98981a570e6dd38433b320f771ca3e3, remote blob b138f02505e2f2c9e4b307063da01fc980e0bfa9). Two clean runner replicas check out fixed historical commit, verify source and local patch tree identity, use pinned NDK version, avoid binary cache, compare outputs against historical member digests, record toolchain/build logs and JSON only. No APK, publication, signature, trusted pin or protection changes; native binaries not uploaded or executed. New CI not yet listed at first check, reproduction results unverified. Next: inspect actual CI results and environmental differences if any, continue independent provenance, accessibility/shared-storage review, and provider acceptance. Existing quarantine unchanged. Quota unavailable; checkpoint saved.
