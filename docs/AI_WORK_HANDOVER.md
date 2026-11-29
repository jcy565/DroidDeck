# DroidDeck AI — Work 종합 개발 인계서

기준일: 2026-11-28. 새 Work 세션의 첫 문서. 아래 최신 상태는 과거 문서의 오래된 상태보다 우선한다. 원본 문서와 Git 이력은 세부 설계 및 검증 증거로 보존한다.

## 0. 사용자 지정 최우선 규칙: 할당량 5% 인계

**어떤 기능 개발, 빌드, 테스트보다 인계서 보존이 우선이다.**
- Work 시작 및 주요 단계 전후에 사용 가능한 공식 사용량 정보를 확인한다. 5시간/주간 등 적용되는 제한 중 하나라도 잔여량이 5% 이하이면 즉시 신규 작업을 중단하고 이 문서의 최신 체크포인트를 갱신한다.
- 사용량 경고, 예상 소진, 중단 위험이 있거나 잔여량을 조회할 수 없다면 5%까지 기다리지 말고 선제적으로 갱신한다. 접근 불가능한 수치는 추측하지 않는다. 사용자에게 필요한 경우 사용량 확인을 요청한다.
- 기능 단위 변경/커밋, 테스트 완료/실패, CI 시작/종료 때마다 체크포인트를 저장한다. 한도 직전까지 기록을 미루지 않는다.
- 5% 이하에서는 새 코드, 긴 조사, 추가 빌드/테스트를 시작하지 않는다. 이미 수행한 변경, 정확한 브랜치/HEAD, 미커밋 파일, CI 실행 ID/상태, 테스트 근거, 오류, 다음 작업/명령, 안전 제약을 기록한다. 실행 중인 CI를 임의 취소하지 않는다.
- 작업 브랜치에 인계서를 커밋하고 실제 원격 저장을 확인한다. 저장 실패 시 현재 대화와 로컬 문서로 최소 인계 정보를 즉시 제공한다. 할당량이 회복되면 이 문서에서 재개한다.
- 이 규칙은 프로젝트 작업 지시이며 제품 한도를 제어하거나 에이전트의 실시간 조회를 보장하는 설정이 아니다. 사용자는 설정 → 사용량에서 확인할 수 있다. 유료 추가 사용량 구매나 업그레이드를 자동 수행하지 않는다.

## 1. 재개 기준

- 저장소: https://github.com/jcy565/DroidDeck
- 공식 기준: 0.7.1 / cdff94e72c45da50af43bbceff28effaf0179caf
- 최신 작업 브랜치: ai-independent-apk-verification-next
- 인계서 작성 직전 HEAD: 86dbed8baba892dfd9e8b3c6f2234b3aab776f36 (인계서 커밋 이후 HEAD는 다시 확인).
- 최신 성공 APK 소스: ai-device-validation-next / 3f3eaab6920c8f149dd5bd9ad34a77962b6baeb8.
- 후속 staging: ai-release-signature-next / 946b4e3ddbfe6df42f9449f330068b5ba7696bd9. 독립 검증 브랜치는 이를 계승. APK 성공 소스 대비 인계 전 13 commits ahead, 0 behind; 변경 7개 파일은 검증/키 생성 도구 및 문서, 별도 검증 workflow. 최신 브랜치 전체 APK를 다시 빌드했다는 의미가 아니다.
- 공식 main/공식 릴리스 보존. 강제 push 금지. 실행 중인 빌드 브랜치 변경 금지. 진행 중인 CI 확인 및 ancestry/expected HEAD 확인 후 비강제 통합. 성공판 아티팩트 보존.
- 대상 Galaxy S23+ 8 GB, Android ARM64. RE7: 검은 화면, 무음, 약 24초 후 LOW_MEMORY, 설정 720p/DX12/저텍스처에도 1080p 복귀 관측. DD-Turnip v0.9.1 환경에서의 과거 관측이며 최신판 원인/해결 여부는 미검증.
- 기능 구현률 85~90%는 과거 주관적 추정일 뿐 정량 지표 아님. 실제 기기 D01~D08 0/8. 배포 미승인.

## 2. 최신 검증 사실 (우선 참조)

| 항목 | 결과 |
|---|---|
| OCR 활성 통합 빌드 | [46111306535](https://github.com/jcy565/DroidDeck/actions/runs/46111306535) 성공, 필수 9/9, 공식 배포 4개 생략 |
| Android | JUnit 590 XML, 4271/4271 통과, 실패·오류·건너뜀·중복·이전 성공판 대비 누락 0 |
| Python 및 네이티브 | Python 2199 보고, 2149 통과, 50 skip, 실패 0; 네이티브 작업 성공 |
| 서명 보호 | 별도 모의 환경 5/5 통과 (실제 키 서명 아님) |
| OCR 패키징 | 1012개 일반 파일 인벤토리 대조, OCR 39개, Hani/Jpan/Latn 모델 포함 |
| Android 독립 검증 | [46113827368](https://github.com/jcy565/DroidDeck/actions/runs/46113827368) 성공; job 140883055366 실제 로그 확인. APK ZIP 및 APK 해시 OK, v2=true, v3=true, signer 1명, aapt 패키지 확인. v1=false는 해당 apksigner 보고값; 별도 Java JAR 검증 기록과 구분. v3.1/v3.2/v4=false. |
| 독립 배포용 개인 서명 | 미완료. 현재는 공개 테스트 인증서 APK |
| 기기 설치, 실행, 성능 | 미검증. 배포·실기 승인 아님 |

고정 아티팩트 (실제 ZIP을 내려받아 SHA-256, CRC, 내부 목록 대조한 이전 기록):
- APK ZIP 15250811269: 9bcb719ddcad35148d90ffed0da6494d4fc9bb2e0339c70d3448a6223b630616
- APK app-release.apk: a2b72cf82e4bdad9dd264c4bcc7774658ce7e8fdbf1c2b8dc2111f9da4fb1eaf (105537979 bytes)
- 인벤토리 ZIP 15250111273: 86895699426e54052f6732577639794c9dcc0011dedff444d37f8253bd17f1ae
- JUnit ZIP 15250811254: a46aaf76d64378c02945f69cc2e03223b49ba570202938c5fd35cb0c550ea126
- 패키지 com.droiddeck.launcher.ai; 공개 테스트 인증서 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc; 공식 인증서 b241ea7d77822d39b89d3227e06f3ecf62adec6cbfd38ad06196787991b5d3f0. 공식판 대비 추가 권한 0, provider/taskAffinity 공유 없음 (비교 보고서 기준). 해시/서명 검사와 악성 동작 부재는 다른 주장이다.
- 이전 OCR 활성 성공 46100476853 / 680e197d4553003f5ab92fef45619175806c86dd: 4271 동일 테스트 ID, APK 1012개. 이전 OCR 비활성 성공 46108743293 / 0a87e1b1935d72dad4718d0e6a9a25e9097b8de3: 4271 테스트, APK 602개. 후자는 OCR 시험 후보가 아니다.
- 실제 로그나 파일을 확인하지 않은 결과를 확정하지 않는다. 과거 문서의 로컬 시험 주장은 필요한 경우 재현한다.

## 3. 사용자 요구 및 기능 현황

| 분야 | 구현 및 제한 |
|---|---|
| 한국어 AI/게임 진단 | 규칙 기반 로그 증거·가설 구분, 선택 파일 기반 자연어 제안 및 검증 도구. 자동 원본 변경 금지 |
| ChatGPT | 기존 앱/구독 이용, Android 공유 시트로 사용자가 검토한 요청만 전송, 구조화 JSON 수동 붙여넣기, 요청 UUID·원본·초안 binding, 재개 checkpoint. 로그인/토큰/API/자동 전송 없음. 실기 공유 미검증 |
| 선택형 로컬 AI | MediaPipe tasks-genai 0.10.35 실험 adapter, experimentalLocalAi=true만 활성. 기본 noLocalAi, 모델 미포함. 2B급 양자화 후보, 모델 라이선스·한국어 품질·메모리·SDK 호환·실제 추론 미검증. 2 GiB 여유 메모리 바닥은 휴리스틱. 실제 앱에 유료 API/PC 서버 의존 추가 금지 |
| 설정/모드 | INI/CFG 기존 키 제한, 720p/900p/지원 Unreal 30FPS 제안, 사용자 승인/백업/복원, 단일 파일 ZIP, 원본 해시 검증. 위험한 자동 드라이버/옵션 변경, 범용 바이너리·다중 파일 자동 적용은 미완료 |
| 텍스트 번역 | CSV/TSV/flat JSON, 변수 보존, 제한된 배치/초안/목록/ZIP. 로컬 메뉴 사전, ChatGPT 교환. 신경망 번역 미검증, 사전과 모델 혼동 금지 |
| 이미지 번역 | 정적 파일 Latin/일본어/중국어 OCR, 영역 검토, PNG/TGA/제한 DDS, 목록 및 ZIP. 실제 게임 파일 적용/복구 UI 비활성 유지; 실기 OCR 미검증. 실시간 화면 번역/오버레이 제외 |
| 성능 | Gamescope 10초 실제 프레임, FPS/P95, 같은 기기·게임·장면 비교, 표본 검증 및 취소. SQLite 최대 500건. 측정 인과/향상 보장 금지; 실측 미검증 |
| 호환성 | 게임·런타임·버전별 이력 및 비교. Steam/Epic/GOG 소스 존재, 실제 플랫폼/게임별 실행 검증 별도. Ubisoft/EA 통합 미확인 |
| 저장공간 | 읽기 전용 폴더 분석, 임시/동일 이름·크기 중복 후보, 최대 10000항목 깊이32. 자동 삭제 금지 |
| 독립 설치/업데이트 | AI 패키지와 공식 앱 분리, 공식 APK 자체 설치 차단, 별도 공개 경로/세이브 보호 목표. :ai-core Java17 라이브러리 계약, host API1/module0.1.0/schema1. 번들 코드만 정상 서명 APK로 업데이트, DDAG/DDAM 서명 데이터 업데이트 기반, 실제 생산 키/모델 및 실기 미검증 |
| 실행 중 부하 | 게임 우선, 백그라운드 추론/스캔/폴링 없음, 선택 분석 취소 및 쓰기 전 재확인. 목표 증분 메모리 <20MiB, 중앙 FPS 저하 <2%, P95 악화 <5%는 미측정 목표 |

## 4. 다음 작업 (순서 준수)

1. **서명 검증 결과 인수:** 46113827368 성공 및 실제 로그 재확인. 기존 성공 APK로 계속 진행; 동일 빌드를 이유 없이 반복하지 않는다. 후속 검증 도구 변경은 별도 CI로 검증한다.
2. **소유자 관리 독립 배포 키:** 기존 tools/release/make-release-key.sh는 공식 repo Secrets용이므로 사용 금지. tools/release/make-ai-release-key.sh는 로컬 대화형, 저장소 밖 신규 비공개 디렉터리, PKCS12/RSA3072/alias droiddeck-ai. 기존 키 있으면 재사용. 개인 키/암호를 ChatGPT, GitHub, 클라우드 러너에 보내지 않는다. 사용자의 신뢰 가능한 로컬 환경에서만 실행. 키를 임의 생성/업로드하지 않는다.
3. **실제 재서명 및 검사:** 사용자 관리 환경에 JDK, aapt, apksigner, Python, GNU 도구 필요. tools/release/sign-ai-apk.sh INPUT.apk OUTPUT.apk KEYSTORE KEY_ALIAS APPROVED_INPUT_SHA256 EXPECTED_RELEASE_CERT_SHA256 (6인자). 해시·패키지·입출력 인증서·v2·payload 동일·덮어쓰기 금지 검사. 이전 공개 테스트 및 공식 인증서 재사용 금지. 출력 APK 해시 및 공개 인증서 기록, v2/v3 및 패키지 재확인. 실기/배포 승인과 구분. 현재 로컬 환경의 SDK 제한을 확인하고 사용자가 할 수 있는 단계만 요청한다.
4. **실기 D01~D08** (모두 미검증): D01 기존 공식 앱/세이브 보호·독립 설치; D02 실행/재시작 및 공유 경로 보존; D03 복제 INI/CFG 미리보기/취소/적용/복구 해시; D04 텍스트/ChatGPT 공유 및 초안 재개/잘못된 응답 거부; D05 복제 이미지 OCR/검토/ZIP; D06 소유 게임 실행/버전 이력; D07 동일 장면 FPS/P95 비교; D08 게임 중 AI/스캔 제한 및 세이브 보존. 사용자 실기 결과 없이 성공 표기 금지. 설치 오류 발생 시 메시지 기록하고 중단; 공식 앱 삭제/보호 해제 금지.
5. **RE7:** D01~D03 이후 최초 설정 그대로 실행 관측. 게임 버전, Proton/호환 레이어, 드라이버, 실제 출력과 내부 해상도 별도 기록. 검은 화면/무음/LOW_MEMORY 재현 여부, 로그와 메모리/온도 관측. 원인 단정 금지. 한 설정 그룹씩 승인 후 검증·복원; 실행 실패 상태에서 FPS 비교 금지. 같은 장면 반복 측정.
6. **실험 로컬 AI:** Gradle 실험 빌드 및 SDK 의존/ABI/개인정보·라이선스, 모델 해시와 신뢰 출처, 실제 추론/취소/native close/메모리 확인. 기본 비활성 유지. 게임 실행 우선. 모델/AI 데이터 공개 키는 별도 검토; 신뢰되지 않은 dex/native code 다운로드 금지.
7. **남은 기능 및 출시:** 실기 결과 기반 결함 수정, 번역/이미지 실제 적용·복원 안전성, 엔진/AI update matrix, 멀티파일/플랫폼 확장 검토. 공식 upstream 병합은 별도 브랜치에서 full regression; 이전 공식 1534cf1 시험 병합 1260파일 변경/4충돌 기록 확인. 사용자 승인 및 모든 출시 기준 전 정식 배포 금지.

## 5. 코드와 검증 참고 위치

- .github/workflows/build.yml: 필수 CI/branch allowlist/OCR 플래그/테스트 키, [build apk] 조건. 기본 로컬 AI OFF.
- .github/workflows/ai-independent-apk-verification.yml: 읽기 전용, 기존 성공 artifact/source/hash pin, 실제 SDK v2/v3/aapt 검증. 별도 브랜치에서 성공.
- tools/ci/verify-development-apk.py, apk_inventory.py, check_ocr_inventory.py, apk_signer_report.py, compare_official_apk.py: 실제 아티팩트/권한/서명 보고서 검증.
- tools/ci/android_test_summary.py, compare_unit_test_results.py: JUnit 오류/중복/집계 검사. 후속 strict --require-identical-passes 옵션은 비교용이며 새 테스트 추가 자체를 금지하지 않음. 정당한 ID 변화는 diff 검토.
- tools/release/sign-ai-apk.sh, test_sign_ai_apk.py, make-ai-release-key.sh, publish_ai_data.py: 독립 서명/데이터 도구.
- :ai-core, AiHostBridge, GameAgent, GlossaryStore, ModelRelease, MenuTranslationProvider, GameConfigPreview, GamePatchDialog, FileManagerScreen: 기능 경계. 실제 경로는 Git 검색으로 확인.

## 6. 절대 준수 사항

공식판/세이브/사용자 데이터 보호. 공식 main, release, 태그, 배포 비밀 및 기존 키 임의 변경 금지. 사용자 승인 없는 원본 쓰기/삭제 금지. 유료 API·자동 구매·PC 서버 의존·자동 외부 데이터 전송 금지. Android/Play Protect/DRM/열 보호 우회 금지. 모델 출력은 신뢰하지 않으며 파일 접근·검증·쓰기 권한을 호스트에서 제어한다. 민감 로그/토큰/개인 키/암호 공유 금지. 기기 검증과 모의/단위 테스트 및 패키징을 구분한다. 실패와 skip을 숨기지 않는다. 실제 작업보다 문서 반복이나 불필요한 빌드를 늘리지 않는다.

## 7. 세부 원본 문서 (삭제하지 않음)

- [AI_HANDOVER.md](AI_HANDOVER.md): 장기 개발 이력/검증 근거.
- [AI_DEVELOPMENT_STATUS.md](AI_DEVELOPMENT_STATUS.md): 단계별 구현 및 상태 이력.
- [AI_PROJECT_SPEC.md](AI_PROJECT_SPEC.md): 사용자 요구 및 우선순위 변경.
- [AI_NEXT_TASKS.md](AI_NEXT_TASKS.md): 초기 작업 계획; 최신 순서는 본문 4절.
- [AI_DEVICE_ACCEPTANCE.md](AI_DEVICE_ACCEPTANCE.md): 실기/서명 절차 및 해시.
- [AI_SECURITY_REVIEW.md](AI_SECURITY_REVIEW.md): 보안 경계.
- [AI_MODULE_ARCHITECTURE.md](AI_MODULE_ARCHITECTURE.md): AI 계약, DDAG/DDAM, 모델 lifecycle/rollback/retire.
- [AI_AGENT_RUNTIME.md](AI_AGENT_RUNTIME.md): 로컬 추론 실험 및 한계.
- [AI_RUNTIME_BUDGET.md](AI_RUNTIME_BUDGET.md): 성능 예산.
- [AI_TRANSLATION_PROVIDER.md](AI_TRANSLATION_PROVIDER.md): 번역 adapter/사전 및 모델 후보.

## 8. 최신 체크포인트 — 이후 Work가 갱신

- 2026-11-28: 독립 APK 검증 46113827368 완료(success). 실제 job 로그에서 v2/v3 true 및 1 signer, package 확인. 기존 성공 APK와 동일 해시. 개인 배포 서명 및 기기 미검증.
- 인계 직전 브랜치 HEAD 86dbed8baba892dfd9e8b3c6f2234b3aab776f36. 인계 커밋 후 실제 HEAD 재조회.
- 다음 행동: 기존 성공 후보 보존; 소유자 로컬 키/서명 환경 확인. 사용자의 물리적 기기 또는 키가 필요한 부분은 명확히 요청하고, 없는 상태에서 결과를 꾸미지 않는다.
- Work의 5시간/주간 잔여량 조회 가능 여부는 세션마다 확인. 5% 이하/경고/조회 불가 시 0절 적용. 앞으로 매 체크포인트에 실제 변경/결과/근거/다음 단계/미완료를 기록한다.

### 2026-11-28 Work 재개 — 4절 1단계 인수 완료

- 재개 HEAD `52a30eae1184e9fa2a7a739deb0b94f36dc66bf9`. 이 브랜치의 Actions 실행 목록 1건, 실행 중 0건. 실행 46113827368 / job 140883055366 성공. 원본 로그에서 reviewed.zip 및 reviewed.apk SHA-256 검사 OK, v2/v3 true, signer 1명, 공개 테스트 인증서 및 AI 패키지 일치를 확인했다.
- 빌드 46111306535의 APK artifact 15250811269는 조회 시 미만료, GitHub가 보고한 ZIP digest는 2절과 일치. 새 빌드/서명/기기 시험은 시작하지 않았다.
- 다음 순서인 4절 2~3단계는 소유자 PC에서 진행한다. 이 Work 환경에는 java, keytool, python3, sha256sum이 있으나 PATH에서 aapt, apksigner, adb를 찾지 못했다. 소유자 PC의 OS·Android Build Tools 준비 여부와 기존 독립 키 보유 여부만 확인할 것. 키 파일·암호는 전송하지 않는다. 재서명 이후 공개 인증서 및 APK 해시와 v2/v3 결과를 기록하고 D01로 진행한다.
- 공식 잔여량 수치 조회 불가. 단계별 기록 방식 적용. 이 단계의 변경은 본 문서 한 파일이며 앱 소스 변경 및 미커밋 개발 파일 없음.

### 독립 배포 서명 도구 보완
- 기준 HEAD 39cc0b4ec3fcfeb0c2221dfa2da612ba354d0031. 출력 APK가 v2만 통과해도 게시되던 경로를 수정했다. v2/v3를 명시적으로 요청하며 출력의 v3 확인 전에 최종 파일을 만들지 않는다.
- bash 구문 검사 및 로컬 모의 Android 도구 테스트 5/5 통과. v3 누락·false에서 출력 및 임시 파일 미잔존 확인. 개인 키는 사용하지 않았다. 실제 서명과 D01~D08은 미검증.
- 할당량 조회 불가로 단계별 저장. 다음은 D01 설치 전후 패키지 상태를 읽기 전용으로 기록하는 도구 및 별도 검증 CI.

### D01 패키지 상태 조회 추가
- 기준 HEAD e20be95b5f21d64875be40de8f52e8fa582bcba2. 현재 Android 사용자에 대해 공식판과 독립판의 정확한 패키지 이름 및 versionCode를 출력한다. 저장소의 기존 ADB 기기 선택 로직을 사용하며 설치·실행·쓰기 명령을 호출하지 않는다.
- 로컬 모의 조회 3/3 통과. 부재, 이름이 비슷한 패키지, 잘못된 응답 및 중복 응답을 검사했다. 실제 Galaxy S23+ 및 세이브 데이터는 미검증. 설치 전후 실행 방법은 AI_DEVICE_ACCEPTANCE.md에 기록했다.
- 다음은 두 변경을 독립 검증 workflow에 연결해 호스트 회귀 및 기존 APK의 SDK 검증 결과를 확인하는 단계다.

### 서명·기기 호스트 테스트 CI 연결
- 기준 HEAD 11cf94158cac3e4cf13204992d961339a233a989. 전용 경로 필터를 가진 읽기 전용 workflow를 추가했다. 모의 서명 테스트, 서명 보고서 파서, D01 조회 테스트만 실행한다. 전체 APK 빌드 또는 소유자 키가 필요하지 않다.
- 다음은 이 커밋으로 시작되는 AI release tool tests의 실행 번호·로그·종료 상태 기록. 실제 서명과 설치 전후 조회는 여전히 미검증.
- CI 시작 확인: a6d5ac05bf2769d72de4a43244fe8dbe7109a829 / 실행 46114365598 in_progress. 실행 중인 브랜치 보호를 위해 로컬에 기록하고 종료 후 원격에 함께 저장한다.
- CI 종료 확인: 실행 46114365598 성공. job 140884736950 원본 로그에서 서명 도구 5/5, 보고서 파서 3/3, 기기 패키지 조회 3/3, 총 11/11 통과. 실패·skip 없음. 공개 테스트 APK의 기존 독립 검증 결과는 2절 참조. 전체 APK 재빌드 없음.
- 다음 재개점: 소유자 환경에서 기존 성공 APK 재서명 후 출력 해시·공개 인증서 지문을 기록한다. D01은 설치 전후 동일한 기기와 사용자에서 조회하고 실제 세이브를 별도 확인한다. 키·기기 없이 D01~D08 판정은 보류한다.

### 앱 설정 미리보기와 복구 경로
- 기준 HEAD cdefc507ca2e56a85d1ffec249717dfbe0d9eb4f. 기존 섹션 인식은 줄 끝이 닫는 괄호여야 했다. 주석이 달린 다음 섹션의 키를 이전 섹션 키로 간주하는 경우를 수정했다. 해석이 모호한 헤더에서는 제안을 중단한다.
- Unreal 자동 제안과 편집기의 섹션 인식을 일치시켰다. 첫 줄의 UTF-8 BOM을 보존하며 값 양옆의 공백, 탭, 혼합 줄바꿈을 유지한다. 주석 경계, BOM이 있는 전역 키, 미리보기→적용→복구 바이트 왕복 테스트를 추가했다.
- 실제 앱 소스와 기존 JUnit 테스트를 컴파일하는 별도 JVM workflow를 추가했다. 아직 이 변경의 테스트 통과 및 실기 동작은 확인되지 않았다. 할당량 조회 불가로 단계별 저장, APK 재빌드 없음.
- 설정 회귀 CI 시작 확인: 46114614765 / 085a58e9e036676dbb7c20be6654d6a613ba2737. 실행 중 원격 브랜치를 유지하고 로컬 체크포인트에 기록.
- 설정 CI 46114614765 성공. job 140885523379 원본 JUnit 로그 OK (34 tests). 디스크에 저장한 복제 파일의 적용·복구까지 JVM에서 확인했다.

### 번역 파일 UTF-8 BOM 지원
- 기준 HEAD 085a58e9e036676dbb7c20be6654d6a613ba2737. CSV/TSV/flat JSON 번역 파일에서 시작 BOM을 형식 검사·행 추출 때만 제외하고 원본과 출력에 보존한다. 네트워크 응답/메타데이터에 쓰는 공통 JSON 파서의 허용 범위는 그대로다.
- 파일 탐색과 제작 UI가 쓰는 형식 검사, 변수 검증, 선택 행 편집, ZIP 출력 및 다시 불러오기에 3개 형식을 모두 포함하는 JUnit 테스트를 추가했다. 새 CI 로그 대기. 실제 기기 D04 미검증.
- 번역 회귀 CI 시작 확인: 46114711476 / 508f98ee183bcbbf59851fbedd8e9ce30a0d42d9. 실행 중 변경은 로컬에서 준비한다.
- 번역 CI 46114711476 성공, job 140885812759에서 JUnit 35/35 통과 확인.

### 게임 시작 시 패치 쓰기 및 백업 조회 중단
- 기준 HEAD 508f98ee183bcbbf59851fbedd8e9ce30a0d42d9. GamePatchDialog의 적용·복구가 백업/검증을 마친 직후, 파일 교체 직전에 코루틴 취소와 세션 상태를 다시 검사한다. 최종 검사에서 중단된 적용은 이번에 생성한 백업만 정리한다. 복구 중단은 기존 백업을 보존한다. 세션 상태 검사와 파일 이동 자체는 단일 트랜잭션이 아니다.
- 대화상자를 열 때와 복구 후의 백업 이력 검색도 여유 메모리 및 게임 상태에 따라 보류하고, 디렉터리 순회와 레코드마다 중단을 허용한다. 세션 전환을 모사한 적용·복구·조회 회귀 테스트를 추가했다.
- 다음은 해당 커밋에 대한 Kotlin JVM 회귀 결과 확인. Android UI 컴파일·실제 기기 및 성능 수치는 별도 검증 대상이다.
- 게임 상태 재확인 CI 시작: 46114862256 / 934a13a3fc96e868291b396cd48929a693e627d2. 실행 중 원격 브랜치를 유지한다.
- 세션 전환 및 백업 CI 46114862256 성공, job 140886281698에서 37/37 통과 확인.

### Android 소스 통합 컴파일
- 기준 HEAD 934a13a3fc96e868291b396cd48929a693e627d2. 검증한 성공판의 packs ZIP을 SHA-256으로 고정한 읽기 전용 workflow를 추가했다. OCR 활성/기본 로컬 AI 비활성 앱과 실험형 AI 활성 앱 양쪽에서 compileReleaseKotlin만 실행한다. Rust 및 Vulkan 네이티브 빌드와 APK 패키징은 이 소스 검사 범위 밖이다. 개인 키·모델·기기를 사용하지 않는다.
- 다음은 Gradle 실행과 실제 SDK 의존성 컴파일 결과 확인. 실험형 빌드가 통과해도 실제 추론·ABI 실행·메모리 검증은 별도다.
- Android 소스 CI 시작: 46114950805 / a4b7ce2fd4c00e85ebc39504e20a37901f7b1602. 원격 브랜치를 유지하며 결과를 기다린다.
- 로컬에서 다음 변경 준비 중: AI 취소/제한 시간 범위에 모델 검증과 생성 단계를 포함한다. 모델별 SHA-256 확인 및 네이티브 엔진 초기화 사이의 상태 확인을 연결했다. 추론용 여유 메모리 하한과 시스템 저메모리 판단은 같은 조회 결과를 사용한다. 외부 모듈 호출 자체를 강제 종료하지 않는다. 회귀는 취소된 검증이 모델을 열지 않는지 확인한다.
- Android CI 46114950805 성공. job 140886569488에서 기본 AI/OCR 및 실험 로컬 AI/OCR 양쪽의 Gradle 컴파일 단계 성공 확인.
- 위에 준비한 취소/메모리 변경을 반영하며 모델 생성 중 예산 변경 시 close 및 추론 미시작 테스트도 추가했다. JUnit에 GameAgentTest와 실제 ai-core 계약을 포함한다. 새 Android CI에서는 컴파일에 사용한 AAR의 ARM64 ELF와 POM 라이선스 메타데이터를 확인한다. 실제 모델/세이브/키는 사용하지 않는다.
- CI 시작 확인: 21b404888a7a35b956e9e9178a4fa4d3b01a9c53 / 46115320721, 46115320752. 실행 중 HEAD를 유지하고 종료 시 로그·결과를 함께 저장한다.
- Kotlin 호스트 회귀 46115320752 성공. Android 컴파일이 같은 HEAD에서 진행 중이므로 원격 저장은 종료 후 반영한다.

### 통합 검증 완료 — 다음 세션 재개점
- 검증한 소스 HEAD 21b404888a7a35b956e9e9178a4fa4d3b01a9c53. Kotlin 회귀 실행 46115320752 / job 140887728319의 JUnit 원본 로그에서 45/45 통과. 설정·백업·번역·로컬 AI 작업 취소를 포함한다.
- Android 실행 46115320721 / job 140887728155 성공. OCR을 켠 기본판 및 실험 로컬 AI판 모두 실제 :app:compileReleaseKotlin 성공. tasks-genai-0.10.35.aar SHA-256 08faec83df518356c2ededcd3763ba361a8ad708fff6686b19d110f8a11924d8, jni/arm64-v8a/libllm_inference_engine_jni.so의 ELF AArch64 확인. 해당 SDK POM의 라이선스 표기는 Apache 2.0이다. 모델 라이선스와 실제 네이티브 로딩·추론·메모리 사용은 미검증.
- 새 APK/서명/릴리스 없음. 2절에 보존한 이전 APK에는 이번 소스 변경이 들어 있지 않다. 기존 후보 D01~D08과 새 소스의 실기 결과를 섞지 않는다. 다음 실기 단계는 소유자 키/기기, 새 소스의 APK는 사용자 빌드 지시가 필요하다. 작업 종료 시 남은 미커밋 개발 변경 없음. 할당량 조회 불가로 각 단계 결과를 기록했다.

### 모델 검증 취소 및 누적 번역 초안 검증 보완
- 기준 HEAD f5b6f9f15728403249edeb6b59162c59da22ad9f. 이전 CI 8건은 모두 종료 상태(success); 기존 성공 APK와 공식 브랜치를 유지한다. 공식 할당량 조회 기능 없음.
- 모델 파일의 읽기 완료 직후(EOF 포함)와 검증 반환 직전에 게임/메모리/취소 조건을 다시 확인한다. 중단된 신규 import는 임시 파일을 정리하고 기존 모델은 보존한다.
- GameAgent에서 기존 번역 초안의 원본 ID와 변수/이스케이프를 모델 호출 전 검증하고, 새 번역과 합친 전체 초안을 기존 패치 검증기에 전달해 누적 크기 한도를 적용한다. 결과 검증 뒤에도 코루틴 취소 상태를 확인한다. 기존 초안과 EOF 취소 회귀를 추가하고 LocalModelStoreTest를 전용 JVM CI에 연결했다.
- 이 체크포인트는 코드와 같은 커밋에 저장한다. 새 JVM/Android CI 결과 미확인; 다음 세션은 이 커밋의 Actions 실행 ID와 로그를 먼저 확인한다. 실제 키/모델/기기 미사용, APK 재빌드 및 배포 없음. D01~D08 미검증. CI 실행 중 브랜치 변경 금지.

### 이미지 패치 취소 경계와 복구 회귀
- 기준 HEAD 57706bd204204afa6a9321237f0cae608a6a7e11. JVM 실행 46116016857 / job 140889927670 실제 로그 OK (50 tests). Android 46116016835 상태 in_progress/미정. 실행 중 브랜치를 변경하지 않기 위해 별도 staging 브랜치 ai-image-cancellation-staging-next에 저장; 원래 브랜치에서 Android CI 종료/성공 및 ancestry 확인 후에만 비강제 fast-forward 통합.
- 이미지 패치 ZIP 읽기를 최대 64KiB 단위로 나눠 취소 확인, 검증 콜백 전/후 및 해시 반환 직전 확인, 복사 EOF 및 백업/복구 저널 읽기 취소 확인을 추가. 취소 시 새 복사본 정리 및 기존 저널 유지/재개를 회귀로 검사. 실제 적용 UI 활성화 없음. 차단되는 I/O 자체를 강제 중단하지 않으며 파일 교체와 세션 확인은 단일 트랜잭션이 아니다.
- 이미지 아카이브/트랜잭션 테스트를 기존 JVM CI에 연결. 신규 테스트 실행 결과 미확인. 새 APK/개인 키/실기 없음; D01~D08 미검증. 할당량 조회 불가로 코드와 함께 인계 저장. 다음: 신규 CI 확인 및 필요 시 통합, 이후 이미지 원본 검증/실기 준비. 공식 main과 성공 APK 유지.

### 이미지 취소 회귀 통합 및 PNG 원본 검사 강화
- 이전 Android 46116016835 / job 140889927284 실제 로그: 기본/실험형 Kotlin 컴파일 모두 성공, ARM64 ELF 확인. 이미지 staging 46116294167 / job 140890771803 실제 로그 OK (63 tests). 비교 ahead 1 / behind 0 확인 후 기존 작업 브랜치를 538c344d1ebc97502b35b5fc7c9e574062f5f60d로 비강제 fast-forward 완료.
- 통합 브랜치에서 재실행 46116423039 진행 중이어서 동일 HEAD의 기존 staging 브랜치에서 후속 개발. PNG tRNS 중복·순서·색상형식·팔레트/샘플 범위를 검증하고 CRC 계산 중 64KiB마다 취소를 확인한다. PNG 및 저장소 검사 JVM 테스트 연결. Android 기본 BitmapFactory 디코딩 완료 후 취소를 재확인하며 취소된 bitmap을 recycle한다. 네이티브 디코딩 자체 강제 중단은 아님.
- 새 회귀 및 Android 컴파일 결과 미확인. staging CI 종료 및 원래 브랜치 CI 성공, ancestry 확인 후 통합. Android workflow는 통합 뒤 새 이미지 소스를 컴파일한다. 실제 게임 파일 적용 UI는 비활성 유지. 실기 0/8, 신규 APK/개인 키 없음. 할당량 조회 불가로 단계별 저장.

### DDS/TGA 승인 영역 고정 및 출력 취소
- 통합 46116423039 / job 140891182698 실제 JUnit OK (63 tests). 기준 67c4fbc6eebc5149358fa3ee91842e14e28cd774의 PNG 회귀 46116467883 상태 completed/success; 이전 staging CI 종료 성공 후 동일 staging에서 개발. 원래 작업 브랜치와 모든 staging CI 확인/로그 및 ancestry 확인 후 통합할 것.
- DDS 인코더/검토기가 승인 영역을 독립 스냅샷으로 유지하고 오버플로 없는 좌표 검증을 사용한다. DDS 블록과 TGA 행을 읽은 후 출력 전 취소를 재확인한다. 중단 시 출력 스트림 자체에 이미 쓰인 바이트는 되돌리지 않으므로 기존 호출자의 임시 파일 정리/원본 보호 정책은 유지해야 한다. TGA 구조 검사 시작/완료 시 취소 확인.
- DDS/TGA 기존 및 신규 회귀를 전용 JVM CI에 연결. 신규 회귀 결과 및 Android 컴파일 미확인. 실제 적용 UI 비활성, 기기 0/8, 신규 APK/개인 키 없음. 할당량 조회 불가로 코드와 인계 동시 저장.

### 텍스트 패치 조회 및 초안 무결성
- DDS/TGA staging 46116548417 / job 140891567466 실제 로그 OK (84 tests). 원래 작업 브랜치 대비 ahead 2/behind 0 확인 후 28dc72c9ee01a2be1fa282ffcb7dc9322fb6afce로 비강제 fast-forward 완료. 원래 브랜치 CI를 보호하기 위해 후속 코드는 기존 staging에 저장.
- GamePatchStore의 파일/백업 읽기 중 및 EOF 후 checkpoint를 확인한다. 이력 조회에서 checkpoint 예외(취소/게임 상태 변경)를 손상 백업으로 오인해 삼키지 않는다. 복원 후보 반환 직전 현재 파일 해시를 재확인한다. 실제 복원 전 검사도 기존대로 유지. 조회와 외부 파일 변경은 원자적이지 않다.
- TranslationDraftStore는 잘못된 UTF-16 surrogate가 해시/저장 과정에서 다른 문자로 바뀌지 않도록 대상/원본/초안 값을 검사한다. 불완전하지만 유효한 Unicode 번역 초안은 계속 저장 가능하다. 저장소 테스트를 JVM CI에 추가.
- 신규 테스트 및 최신 Android 컴파일 미확인, 실제 기기 0/8, APK/키/배포 없음. 할당량 조회 불가, 코드와 인계 동시 저장. 다음: 양쪽 CI 확인 후 비강제 통합, 최신 소스 Android 검증.

### ChatGPT 교환 체크포인트 취소 및 UUID/Unicode 검사
- 기준 632f8a1028028193e1d4bd99cff80003af2f7e09, staging 46116709235 / job 140892067915 실제 JUnit 로그 OK (93 tests). 통합 Android 46116662577 in_progress/미정; 원래 브랜치는 변경하지 않고 staging에서 후속 작업.
- ExchangeCheckpoint 저장의 최종 이동 전 및 읽기 도중 취소 확인, GamePatchDialog의 코루틴/게임 예산과 연결. 저장 취소 시 기존 재개 정보 보존, 신규 임시 파일만 정리. 자동 공유/전송 없음. GameAgent 외부 교환의 UUID 형식 정규 검증, 잘못된 UTF-16 거부, 로그 꼬리 경계의 surrogate 분리 방지. 경계가 달라진 이전 요청은 fingerprint 불일치 시 새 요청 필요.
- ChatGPT 교환 및 체크포인트 기존/신규 JVM 테스트 연결, Android workflow 경로 보완. 신규 테스트 및 Android 소스 컴파일 미확인. 기기 0/8, APK/키/배포 없음. 공식 할당량 조회 불가로 코드와 인계 동시 저장. 다음: CI 결과 및 ancestry 확인 후 통합, 최신 Android 컴파일.

### 서명 모델 검증 및 정리 안정성
- staging 46116918317 / job 140892706515 실제 JUnit OK (106 tests). Android 46116662577 / job 140891924333 기본/실험형 컴파일 성공 및 ARM64 확인. ahead 2/behind 0 및 종료 상태 확인 후 원래 브랜치를 8d9510df8c90b23121e79e31564c335f1db7780d로 비강제 통합. 통합 CI 보호를 위해 다음 변경은 staging에 저장.
- ModelRelease는 읽기 완료 직후 및 검증 반환 전 예산 확인, 잘못된 저장소 경로 거부, 정리 후보의 파일 크기/수정·생성 시각/가능한 파일 식별자를 검토 상태에 바인딩하고 삭제 직전 재검사한다. 이는 파일 시스템 메타데이터 기반 검사이며 외부 변경과 삭제를 원자적으로 묶거나 콘텐츠를 인증하지 않는다. 정리 취소 후 기존 정책대로 orphan이 남을 수 있다.
- AiModelUpdates의 검토 명세 바이트를 방어 복사하고 GamePatchDialog의 모델 가져오기/rollback/정리 콜백에 코루틴 취소 검사를 연결. 실제 개인 키/모델은 사용하지 않으며 신규 JVM 테스트는 생성한 시험용 키와 가짜 바이트만 사용한다.
- 신규 ModelRelease 회귀와 기존 테스트를 JVM CI에 연결하고 Android 경로 필터를 보완. 신규 테스트 및 Android 컴파일 미확인. 실기 0/8, APK/키/배포 없음. 할당량 조회 불가로 코드와 함께 저장. 다음: CI 결과/ancestry 확인 후 통합, 실기 준비.

### 서명 메뉴 사전 상태 무결성 및 취소
- 기준 26c702dfe1120129472df7a7a42efef0c836a9d5, 모델 CI 46117306975 completed/success. 이전 staging CI 종료 성공 확인 후 동일 브랜치 사용. 통합 Android 46117252262 및 모델/사전 CI 결과를 확인한 후 ancestry에 따라 비강제 통합.
- GlossaryStore 상태 파일에 SHA-256 체크섬과 신규 magic을 추가. 기존 상태는 읽을 수 있고 정상 설치/rollback 때 새 형식으로 저장한다. 손상된 최고 버전/메타데이터 검출, 파일 크기 제한 읽기 및 잘못된 디렉터리 거부. 체크섬은 우발적 손상 검출용이며 공격자에 의한 상태 재작성·롤백 방지의 암호학적 보증이 아니다. 번들 RSA 서명 검증은 유지한다.
- 사전 가져오기 EOF 이후 및 저장 전 예산 확인, UI 코루틴 취소 연결. 테스트는 시험용 키/가짜 데이터로 기존 상태 마이그레이션, 손상 및 취소 시 원본 보존을 검사한다. 신규 JVM 및 Android 결과 미확인. 실기 0/8, 신규 APK/개인 키/배포 없음. 할당량 조회 불가로 코드와 함께 인계 저장.

### 게임 성능 측정 관측 일관성
- 기준 7fffd4873945ff53279d1aebadcaadf04a08c7d5. 사전 CI 46117403906 completed/success, Android 46117252262 in_progress/미정. 사전 CI 종료 성공 이후 기존 staging에서 진행. 이전 모델 CI 46117306975 / job 140893891540 실제 OK (113 tests).
- 명시적 10초 측정의 게임 ID/라이브 프레임/Steam 포커스/PID/해상도 동일성 검사를 호스트 테스트 가능 함수로 분리하고 각 프레임 스냅샷 전후 및 요약 전후에 재검사한다. 관측 필드는 원자적 스냅샷이 아니므로 짧은 전환을 모두 감지한다는 보장은 없다. 장면 이름은 80자 및 제어문자 검증, 비교 조건이 달라지면 비교 불가 처리. 성능 인과관계 주장 없음.
- 기존 및 신규 성능 회귀를 JVM CI에 연결. 새 Android 소스 검증/실기 수치 없음. 기기 0/8, 신규 APK/개인 키/배포 없음. 할당량 조회 불가로 코드와 인계 동시 저장. 다음은 CI 검증 및 ancestry 확인 후 통합, 호환성 기록 검증 보완.

### 호환성 실행 기록 범위 검증
- 성능 staging 46117523145 / job 140894564022 실제 로그 OK (130 tests), 사전 46117403906 / job 140894193843 OK (118 tests), 통합 Android 46117252262 / job 140893735015 기본/실험판 컴파일 성공. 기존 작업 브랜치 ahead 3 / behind 0 확인 후 b104c32e47d59cb24586fbadf886fcd254cf8267로 비강제 통합. 후속 변경은 CI 보호를 위해 staging에서 저장.
- GameHistoryQuery 게임 ID/버전의 제어문자·잘못된 Unicode를 거부, 조회된 행의 게임과 버전 범위를 재검증. GameRunHistory는 커서 이동 전후/종료 시 checkpoint로 조회를 취소하고 잘못된 시간/초과 행을 거부한다. 서비스는 코루틴과 게임/메모리 상태를 조회 및 로그 분석 전후 재확인하고, 요약 입력의 100개 상한과 기록을 검증한다. 기존 기록 자동 삭제/수정 없음. 잘못된 기존 기록이 발견되면 조회 오류로 처리한다. 게임 ID 버전 검사는 실행 자체의 성공 증명이 아니다.
- 순수 JVM 쿼리 회귀를 CI에 추가, Android 서비스 회귀는 기존 앱 테스트 경로에 저장했으나 전용 JVM CI에는 Android 의존성으로 포함하지 않았다. 최신 테스트·Android 컴파일·실기 미확인. D01~D08 0/8, 새 APK/키/배포 없음. 할당량 조회 불가로 코드와 인계 동시 저장. 다음: 양쪽 CI 결과 확인 후 통합 및 실기 검증 준비 정리.

### D01 실기 증거 비교 도구 보완
- staging 46117644902 / job 140894941321 실제 JUnit OK (136 tests); 통합 JVM 46117610261 / job 140894831009 OK (130 tests). 통합 Android 46117610244는 조회 시 진행 중이므로 기존 작업 브랜치 b104c32e47d59cb24586fbadf886fcd254cf8267를 변경하지 않는다.
- 읽기 전용 패키지 조회에서 Android 사용자 전환 여부를 최종 재확인. 오프라인 JSON 비교에 엄격한 스키마/크기/중복 키 검사, 공식판 버전 유지, 독립판 최초 설치 전 부재/설치 후 기대 versionCode 검증을 추가. 도구는 ADB 쓰기/설치, 기기 동일성/서명/세이브 확인을 하지 않으며 D01 전체 성공을 반환하지 않는다. 기존 APK와 새 소스의 차이를 실기 문서에 명시.
- 새 Python 모의 테스트 및 기존 release tool CI를 staging에도 연결. 실제 키/기기/게임 사용 없음, 신규 APK 없음. 공식 잔여량 조회 불가로 코드/인계 동시 저장. 다음: Android와 staging CI 종료 및 실제 로그 확인, ancestry에 따른 비강제 통합. 사용자 APK 빌드 지시 및 실제 소유자 서명/기기 검증 필요.

### 최신 소스 수동 APK 빌드 경로 준비
- staging 46117776849 / job 140895333745 실제 Python 결과 5+3+6=14 테스트 통과. Android 46117610244 / job 140894831154 기본/실험판 컴파일 성공 및 ARM64 확인. staging 대비 기존 작업 브랜치 ahead 2/behind 0 확인 후 80f64eb40bd69e9d96f65bcfc3b4c6fb45881724로 비강제 통합. 이전 최신 JVM 136/136(46117644902) 유지. 통합 CI 보호 위해 다음 변경 staging에 저장.
- Build APK의 기존 workflow_dispatch 경로에서 독립 검증 브랜치의 OCR 활성 및 실패 APK 진단 보존을 준비. 자동 push 브랜치 목록, 작성자 검사, 개인 키 검사, 정식 main 서명/게시 가드 변경 없음. 별도 APK 빌드나 workflow dispatch 호출 없음. 실험 로컬 AI 기본 false. 수동 실행 및 검증 절차와 정적 회귀를 추가. 정적 테스트가 실제 전체 빌드를 대신하지 않는다.
- 새 CI 결과 미확인, 실제 소유자 서명 및 D01~D08 0/8. 할당량 조회 불가로 코드/인계 동시 저장. 다음: 신규 정적 CI 및 기존 통합 Android/JVM/도구 CI 종료 확인, ancestry 비강제 통합, 사용자 빌드 명시 지시 이후 수동 실행 가능 여부 확인. 기존 성공 APK/공식판 유지.

### 후속 APK 독립 검증 보완
- staging 46118381680 / job 140897198841 17/17, 통합 JVM 46118322222 / job 140897011508 136/136, release 46118322161 14/14. Android 46118322187 조회 시 진행 중이므로 기존 브랜치 80f64eb 유지.
- verify-development-apk.py의 v3 및 선택형 aapt 실제 패키지/versionCode 검증 추가, 동일 검증 임시 APK 사용. 기존 인벤토리 정보와 실제 SDK 결과 구분, 모의 테스트 전용 CI 연결. 신규 테스트 미확인. 실제 새 APK/SDK 검증/키/기기/배포 없음. D01~D08 0/8. 할당량 조회 불가로 코드와 인계 저장. 다음: CI 종료와 ancestry 확인 후 통합. 명시 APK 빌드 지시 필요.

### APK 검증 CI 실패 수정
- staging 46118561356 / job 140897748482 실패: 이전 17개 테스트 통과 뒤 신규 APK 검증 모듈 import SyntaxError line 98. 문자열 치환에서 정규식 끝의 달러와 따옴표가 치환 토큰으로 해석되어 코드 일부가 중복된 것이 원인. 실패한 커밋을 통합하지 않았다. 중복 제거 및 v3 정규식 복구, 주요 함수 각 1개 확인. 회귀 테스트 그대로 유지. 수정판 CI 결과 미확인.
- 통합 Android 46118322187 / job 140897011482 기본/실험형 compileReleaseKotlin 모두 성공, ARM64 확인. 통합 JVM 136/136 및 release 14/14 성공. 수정 staging CI 종료 성공과 ancestry 확인 후 비강제 통합. APK 빌드 승인 없음, 실기 0/8, 개인 키/배포 없음. 공식 할당량 조회 불가로 코드와 함께 체크포인트 저장.

### 최종 통합 및 APK 승인 대기
- 수정 staging 46119587942 / job 140900921715 실제 로그 5+3+6+3+13=30/30 Python 통과. 구문 오류 해결 확인. 기존 작업 브랜치 80f64eb 대비 ahead 3/behind 0, 양쪽 CI 종료 확인 후 405e90afe5c6854d5fca3bc96cde92c61547e961로 비강제 통합 완료. 변경은 빌드/검증 도구 및 문서 7파일이며 앱 소스는 Android 46118322187 기본/실험판 성공 기준과 동일하다. JVM 46118322222 136/136. 통합 release CI 46120105990 in_progress 시점 기록.
- 이전 APK 15250811269 메타데이터: {"expired":false,"digest":"sha256:9bcb719ddcad35148d90ffed0da6494d4fc9bb2e0339c70d3448a6223b630616"}. 현재 조회는 메타데이터 확인이며 새 다운로드/서명/기기 시험 아님.
- 현재 연결 도구에서 새 workflow_dispatch 실행 기능을 찾지 못했다. 명시 사용자 빌드 승인 및 통합 CI 성공 이후 GitHub Actions Build APK 수동 실행(브랜치 ai-independent-apk-verification-next, rebuild_preloads=false) 경로를 사용한다. 승인 없이 자동 빌드 트리거를 추가하지 않는다. 최신 source SHA와 실제 run ID를 기록한 뒤 산출물 및 전체 JUnit 결과 검증. 개인 키/실기/배포 없음, D01~D08 0/8.
- 할당량 조회 불가로 통합 사실 및 다음 행동을 staging 문서에 저장. 통합 CI 실행 중인 원래 브랜치는 변경하지 않음. 다음: 46120105990 결과 확인, 문서 커밋의 비강제 통합, 사용자 명시 빌드 지시/수동 실행. 불필요한 소스 변경 및 반복 빌드 없음.

### 통합 최종 호스트 검증 완료 — 빌드 승인 대기
- 기존 작업 브랜치 통합 release CI 46120105990 / job 140902531174 실제 로그 5+3+6+3+13=30/30 성공. JVM 136/136 및 Android 기본/실험형 컴파일 성공 기록 유지(앱 소스 변경 없음). 문서만 추가한 staging c2c9616d187bfbe24a39b84eb2be98bbb34d5da9와 통합 기준 405e90afe5c6854d5fca3bc96cde92c61547e961 ancestry 확인, ahead 1/behind 0.
- 코드 추가 및 재검증 반복 없이 신규 APK 명시 승인 대기. 현재 연결 도구에는 workflow_dispatch 실행 기능 없음. 승인 후 Actions > Build APK > Run workflow에서 ai-independent-apk-verification-next 선택, rebuild_preloads=false. 만약 UI에서 브랜치/실행 버튼이 보이지 않으면 승인 이후 별도 정식 경로를 확인한다. 실제 APK 빌드/실기/개인 키/배포 없음. 이전 APK와 새 소스 구분 유지. D01~D08 0/8. 할당량 조회 불가로 이 단계도 저장.

### 사용자 APK 빌드 명시 승인
- 사용자 지시: “빌드 시행해줘”. 기존 수동 dispatch 호출 도구 없음. 승인된 기존 Build APK push 경로인 ai-device-validation-next의 [build apk] 조건을 사용한다. 기존 빌드 브랜치 3f3eaab6920c8f149dd5bd9ad34a77962b6baeb8는 최신 통합 1c42b91f23832ddb8727387bd66b7b63b5933d50의 조상(ahead 41/behind 0); 실행 중 CI 없음 확인. 소스/보호 설정을 변경하지 않고 인계 문서만 추가한 커밋을 비강제 fast-forward한다. 공식 main/릴리스/키/기존 아티팩트는 유지한다. OCR true, 실험 로컬 AI 기본 false, 독립 패키지 com.droiddeck.launcher.ai. 작성자/키 검사 등 기존 CI 보호 유지. 빌드 실행 및 결과는 원격 ref 변경 후 실제 Actions 조회로 확인해야 한다.
- 기존 성공 APK는 계속 이전 3f3eaab6920c8f149dd5bd9ad34a77962b6baeb8에 해당한다. 새 APK, 서명, 전체 테스트, 실기는 아직 미검증. D01~D08 0/8. 공식 할당량 조회 불가로 승인 및 소스 체크포인트를 선저장.

### 승인된 신규 APK 빌드 실행 확인
- ai-device-validation-next를 c9742460981a42411334c3d1db7a57140dacd17f로 비강제 fast-forward 완료. 실제 Actions [46121382760](https://github.com/jcy565/DroidDeck/actions/runs/46121382760) / head c9742460981a42411334c3d1db7a57140dacd17f / 조회 상태 in_progress/미정 확인. 빌드 브랜치는 실행 종료까지 변경하지 않는다. 이 인계 갱신은 비빌드 브랜치에만 저장. 기존 APK 및 공식 main 보존. 결과/새 APK SHA-256/전체 Android·Python 테스트/서명은 미확인. 다음: 실제 실행 로그 및 아티팩트 확인, 성공 시 새 APK 독립 검증, 소유자 서명 및 D01~D08. 실패 시 실제 원인에 한해 수정하고 보호 정책 우회 금지. 공식 할당량 조회 불가로 실행 ID 선저장.

### 신규 APK 빌드 중간 검증
- 실행 46121382760, 소스 c9742460981a42411334c3d1db7a57140dacd17f, 현재 in_progress/미정. 소스 고정 job 140906473667 실제 checkout 로그에서 c9742460981a42411334c3d1db7a57140dacd17f 일치 확인. Xbox ARM64 job 140906518448 성공, backend/source 아티팩트 메타데이터 조회: 15253208328 (xbox-arm64), 15253123681 (xbox-corresponding-source). 실제 다운로드/내용 검증은 아직 하지 않았다.
- 조회된 작업: Pin source tree=completed/success; Python and native regression tests=in_progress/미정; Xbox ARM64 backend=completed/success; Store engines host tests=in_progress/미정; components-runner / Pick runner=completed/success; Prepare verified components=in_progress/미정. 아직 새 APK 및 전체 테스트 결과를 성공으로 판정하지 않는다. 빌드 브랜치 변경 금지 유지. 공식 할당량 조회 불가로 비빌드 브랜치에 단계 기록. 다음: 동일 run의 종료/로그/아티팩트 확인 후 성공하면 독립 검증, 실패하면 실제 원인 분석. 소유자 서명/실기 0/8 유지.

### 최신 사용자 지시 — 개발용 APK 빌드 사전 승인 상시 부여
- 2026-11-28 사용자: “앞으로는 승인없어도 알아서 빌드시작해”. 이 규칙은 이전 인계서의 개발용 APK 빌드 개별 승인 요구 및 승인 대기 지시보다 우선한다. 후속 작업 세션에서 필요한 경우 별도 질문 없이 개발 전용 APK 빌드를 시작한다. 단순 문서 변경이나 동일 소스의 중복 빌드는 피하고, 소스 통합·회귀 확인·CI 상태 확인 이후 기존 개발용 빌드 브랜치의 [build apk] 경로를 사용한다. 실행 중인 빌드 브랜치는 변경하지 않고 종료 후 로그 및 결과를 확인한다. 테스트 실패, 키 검사, 배포 보호 등 기존 가드를 우회하지 않는다.
- 허용 범위는 개발용 APK 생성 및 해당 CI 검증에 한정된다. 공식 main/릴리스 변경, 정식 배포, 개인 서명 키 생성·접근·전송, 실제 기기 설치·원본 파일 및 세이브 변경, 유료 서비스는 기존 승인 및 보호 규칙 유지. 할당량 조회 불가 시 선제 인계 유지.
- 현재 승인된 빌드 46121382760 / c9742460981a42411334c3d1db7a57140dacd17f 는 조회 시 in_progress. 중복 빌드나 빌드 브랜치 변경 없음. 이 규칙은 비빌드 브랜치 양쪽에만 저장. 다음: 동일 실행 결과 검증, 필요할 때 자동으로 후속 개발 빌드 진행.

### 신규 APK 빌드 — 스토어 엔진 검증 완료
- 실행 46121382760 / c9742460981a42411334c3d1db7a57140dacd17f / in_progress/미정. Store engines host tests job 140906518449 성공, 실제 Rust 로그: 171 passed, 0 failed, 0 ignored. Xbox/소스 고정/러너 선정 성공 유지. 전체 Python·네이티브 및 컴포넌트 준비는 아직 최종 미확인.
- 조회된 작업: Pin source tree=completed/success; Python and native regression tests=in_progress/미정; Xbox ARM64 backend=completed/success; Store engines host tests=completed/success; components-runner / Pick runner=completed/success; Prepare verified components=in_progress/미정. 새 APK, 전체 Android 테스트 및 실제 서명은 미확인. 기존 성공 APK 보존. 현재 실행을 중복 시작하거나 실행 중 빌드 브랜치를 변경하지 않는다. 할당량 조회 불가로 비빌드 브랜치에 기록. 다음: 동일 실행의 종료/로그/아티팩트 확인; 실패 시 원인 수정, 필요시 별도 승인 없이 후속 개발용 빌드. 실기 D01~D08 0/8.

### 전체 APK 빌드 Python 회귀 실패 수정
- 46121382760 / Python job 140906518436 실패. 실제 로그 test_ci_checks.CiChecksTest.test_ocr_variant_is_shared_by_build_tests_and_isolated_diagnostics 의 OCR 브랜치 고정 목록 불일치 1건. 838/723/651개 시험 보고, 723개 그룹 실패 1 skip 6. 나머지 그룹 세부 skip/집계는 로그 확인 후 기록. 신규 OCR 허용 브랜치를 기대값에 반영하되 기존 공통 플래그/정식 배포/실패 진단 가드를 유지. 기존 test_ci_checks 12개 전체를 release 도구 CI에 연결하여 다음 전체 빌드 전 선행 검증. 추가 테스트는 독립 브랜치 자동 push 미허용 및 실패 진단 포함을 확인한다.
- 기존 빌드 Android job 140907126730 진행 중, 컴포넌트 준비 성공. 실행 중 빌드 브랜치 변경 금지. 수정은 staging에만 저장; 신규 CI 및 기존 APK/Android 종료 확인 전 재빌드하지 않는다. 사용자 상시 승인에 따라 성공한 수정 통합 후 필요시 자동 재빌드. 기존 실패 실행은 성공판으로 간주하지 않는다. 공식 main/키/데이터 변경 없음. 할당량 조회 불가로 코드와 인계 동시 저장.

### OCR 회귀 수정 사전 검증 성공
- staging 46121727140 / job 140907508557 실제 로그 5+3+6+3+13+12=42/42 통과, 기존 test_ci_checks 전체 통과. 작업 브랜치 14c38d6 대비 ahead 1/behind 0 확인 후 37dba4bab658a74ad28e5eb0b9652a0143c41969 비강제 통합. 원래 빌드 46121382760은 조회 시 in_progress/미정; Android job 140907126730 in_progress, 기존 Python 실패 유지. 빌드 종료 전 브랜치를 변경하지 않는다.
- 현재 작업 브랜치 통합 release CI 상태는 별도로 확인한다. 할당량 조회 불가로 staging에 검증 기록을 저장. 다음: 기존 전체 빌드 종료 및 Android 로그 확인, 수정판 통합 CI 성공 및 ancestry 확인 후 [build apk] 경로를 자동 재실행. 원래 실패 실행 APK는 설치 후보가 아니다. 기기/키/배포 없음.

### 수정판 통합 CI 성공 — 기존 Android 빌드 종료 대기
- 통합 CI 46121778821 / job 140907664109 실제 로그 42/42 성공. 기존 실패 Python 실행 838+723+651=2212개 회귀 시험 중 2161 통과, 1 실패, 50 skip; 별도 서명 5/5 통과. 전체 실패 원인은 앞서 수정한 OCR 기대값 불일치. 컴포넌트 artifact 15253643907 (prepared-components) 존재 확인. 신규 APK artifact 미확인.
- 기존 APK 실행 46121382760 조회 시 in_progress/미정. Android job 140907126730 Build 진행 중 관측. 기존 실행 종료 및 로그 확인 후 자동 재빌드; 새 코드 변경 없이 이미 통과한 수정판 사용. 할당량 조회 불가로 비빌드 브랜치에 체크포인트 기록. D01~D08 미검증.

### 전체 APK 실행 종료 및 오류 수정판 자동 재빌드
- 46121382760 전체 failure: Python 기존 OCR 기대값 오류 1건. Android job 140907126730 성공: APK build 7m21s, Android unit tests 12m8s, 실제 XML summary passed=4303 skipped=0, known/other failures 없음. 공개 테스트 인증서 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc, v2/v3 true, OCR inventory matches requested profile. APK artifact 15255210432 ZIP sha256 711f68fba15bc9cc952b642a6486e6a9c916c5d111b160476112fb774ecb88d6; inventory 15253443924 ZIP sha256 37dcec2a21252f96e6708c57c5271d4bade40a1a39162bf2bf94222e336019a8; unit XML 15255120612. 실패한 실행은 최종 후보가 아니다. 공식 sign/packs/announce/catalog skipped.
- 수정판 42/42 staging 및 통합 CI 성공 확인, 기존 빌드 브랜치와 ahead 7/behind 0. 사용자 상시 승인에 따라 최신 수정판으로 [build apk] 비강제 fast-forward 실행. 변경은 Python 테스트 기대값/사전 CI/문서뿐이며 앱 소스 및 보호 가드 동일. 새 실행 ID 확인 전 성공 판정 금지. D01~D08 0/8, 소유자 서명/배포 없음. 할당량 조회 불가로 인계 동시 저장.

### 자동 재빌드 실행 확인
- 실제 신규 실행 46124010382 / d8c84a5faec188c4c3d2cbf61df8b234495a1668 / in_progress/미정. https://github.com/jcy565/DroidDeck/actions/runs/46124010382 . 기존 실패 run 46121382760 결과 및 아티팩트 보존. 빌드 브랜치 변경 금지. 신규 전체 테스트/새 APK/실기 아직 미확인. 다음: 46124010382 종료 및 전체 로그 확인, 성공 시 신규 해시와 인증서 독립 검증, 기기 D01~D08. 할당량 조회 불가로 비빌드 브랜치에 실행 ID 저장.

### 자동 재빌드 중간 상태 확인
- 46124010382: 소스 고정 140914437824, Xbox ARM64 140914507676, 러너 선정 140914507714 성공. 스토어 엔진 140914507592, Python/네이티브 140914507622 (Steam import and game environment tests), 컴포넌트 140914527791 (Mali bridge Linux side) 진행 중. 신규 APK 및 전체 결과 미확인. 빌드 브랜치 변경 및 중복 실행 없음. 할당량 조회 불가로 비빌드 브랜치에 기록. 다음: 동일 실행 결과 및 실제 로그/아티팩트 검증. 실기 0/8, 개인 서명 미완료.

- 후속 조회: 46124010382 스토어 엔진 job 140914507592 completed/success. Python 140914507622 Steam import and game environment tests 진행 중, 컴포넌트 140914527791 x86 preloads FEX guests (glibc 2.31) 진행 중. 현재 6개 조회 작업 중 4개 성공. 전체 APK 결과 미확인. 빌드 브랜치 변경 없음, 할당량 조회 불가로 단계 기록.

- 46124010382 후속 조회: Prepare verified components 140914527791 및 build-runner 140915078226 성공. Compile APK and Android tests 140915109409 queued, Python/native 140914507622 in_progress. 조회 작업 8개 중 6개 성공. 전체 결과 및 신규 APK 미확인. 빌드 브랜치 변경 없음. 할당량 조회 불가로 주요 단계 기록.

- 46124010382 Python/native job 140914507622 completed/success (job 상태 확인, 상세 테스트 집계 미확인). Android 140915109409 in_progress / Build the add-on packs. 조회 8개 작업 중 7개 성공. 신규 APK/전체 실행 결과 미확인. 빌드 브랜치 변경 없음, 할당량 조회 불가로 주요 단계 저장.

- 46124010382 Python/native job 140914507622 원본 로그 확인: 841+720+651=2212개, skip 34+9+7=50, 통과 2162, 실패 0. 별도 서명 도구 5/5 OK. Android 140915109409는 Build the add-on packs 진행 중. 신규 APK 및 전체 실행 미확인. 빌드 브랜치 변경 없음, 할당량 조회 불가로 기록.

- 46124010382 스토어 엔진 140914507592 원본 로그 171 passed, 0 failed, 0 ignored. Android 140915109409 현재 Build 단계 진행 중. 신규 APK/Android 결과 미확인. 빌드 브랜치 변경 없음. 할당량 조회 불가로 주요 단계 저장.

- Run 46124010382 job 140915109409: Build, store library check, testkey v1/v2/v3 signing, signature check, inventory generation, pinned official 0.7.1 comparison and inventory artifact upload all success. Unit tests step 42 in progress; final APK upload and actual device verification pending. No build source changes; quota unavailable.

- Run 46124010382 completed successfully, Android 4303 passed, prior host 2338 passed, total 6641 passed, 50 host skipped. APK artifact 15255820290 (105546315 bytes), inventory 15254459803, unit results 15255448428, packs 15255309103. Development testkey only. Independent post-build verification and D01–D08 actual device checks pending. No build source changes.

### 2026-11-28 실제 기기 설치 차단 — D01 중단 / 보안 검토 우선
- 사용자 Galaxy에서 '악성 앱으로 의심' 설치 차단 화면 제공. 설치 성공으로 기록하지 않는다. 보안 해제, 우회 설치, 탐지 회피 목적의 서명/패키지/권한 변경 금지. 공식 앱 및 세이브 보존.
- 사용자 첨부 app-release.apk 실제 로컬 ZIP CRC 전 항목 정상, 1012 entries, SHA-256 e8cb6c70216be904f7f597c4ab5963a3cefe93c3aa8f8ec40701d6556c77ff70. 내장 VCS revision d8c84a5faec188c4c3d2cbf61df8b234495a1668. binary manifest 직접 파싱: com.droiddeck.launcher.ai, versionCode 19, versionName 0.7.1. keytool 인증서 SHA-256 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc, 공개 테스트 키, 인증서 SHA1withRSA. 이는 악성 판정 원인의 증명이나 안전성 증명 아님.
- Actions 46124010382의 9개 개발 job 성공, 4개 배포 job skip. job 140915109409 원본 로그에서 CI APK v2/v3 true 및 동일 인증서 확인. artifact 15255820290 ZIP digest fb527aa8335280c83486b6242cb7830f1910b3d3c1a0451002462f94f1f195e3. ZIP digest와 첨부 APK digest는 다른 대상; 원본 artifact 내부 APK와 바이트 동일 여부 아직 미확인. 로컬 apksigner 미설치로 첨부 APK v2/v3 독립 검증 미완료.
- manifest 실제 uses-permission 26개(병합 포함), 전체 저장공간, 패키지 설치/삭제 요청, 위치, 카메라, 마이크, WRITE_SETTINGS 등 존재. DUMP 및 BIND_ACCESSIBILITY_SERVICE는 uses-permission이 아니라 호출자 제한 컴포넌트 권한. WirelessAdbPairingService exported=false. 소스 manifest d8c84a5에서 동일 선언 확인. 존재만으로 실제 악성 행위를 추정하지 않는다.
- 다음: 기존 artifact 내부 APK 해시 대조, 공식 기준과 코드/권한 및 의존성 출처 검토, 최소 권한/외부 컴포넌트의 필요성 검토, 공식 보안 검토 경로로 차단 판정 확인. 실제 위험 요소를 제거하는 경우 기능 회귀 검증. 현재 원인 불명, 앱 코드/서명/빌드 변경 없음. D01 차단, D02–D08 미검증. 할당량 조회 불가로 단계별 기록.

### 설치 차단 후속 — 공식 소스 대조 및 접근성 검토
- 첨부 APK 재검사: CRC 정상, 1012개 ZIP 항목, 36개 .so, SHA-256 e8cb6c70216be904f7f597c4ab5963a3cefe93c3aa8f8ec40701d6556c77ff70. minSdk 26, targetSdk 28, compileSdk 34. 공개 테스트 인증서 및 인증서 자체 SHA1withRSA 확인. 로컬 Android SDK 서명 도구 부재, artifact 내부 APK와 동일성은 미확인.
- 공식 기준 cdff94e72c45da50af43bbceff28effaf0179caf와 빌드 소스 d8c84a5faec188c4c3d2cbf61df8b234495a1668의 app/src/main/AndroidManifest.xml 실제 대조: 소스 uses-permission 선언 23개 동일, DUMP/접근성 서비스의 호출자 제한 및 WirelessAdbPairingService 선언 동일. 병합 APK 26개와 구분. home_button_service.xml 및 network_security_config.xml 내용 동일. HomeButtonService.kt 내용 동일. 접근성 설정은 키 이벤트 필터링 및 창 내용 조회 가능; 서비스 코드상 컨트롤러 홈 단축키, 활성 세션 키보드 단축키, 지원 듀얼 화면 관찰 기능이 존재. 추가 화면 관찰 경로 및 권한 필요성을 검토해야 하며, 이 비교는 동작 안전성 증명이 아니다.
- 기존 공식 기능의 권한을 AI가 새로 요청했다는 근거 없음. 탐지 회피 목적의 권한/서명/패키지 변경 금지. D01 설치 차단 유지, D02–D08 미검증. 앱 코드 변경/재서명/재빌드 없음. 다음: 신뢰 가능한 기존 아티팩트 내부 해시 대조, 네이티브 및 의존성 출처와 실제 동작 검토, 불필요한 접근 범위가 입증되면 기능 보존 회귀와 함께 축소, 공식 보안 검토 요청. 할당량 조회 불가로 이 문서만 갱신.

### 설치 차단 후속 — ELF 정적 검사 및 Gradle 의존성 비교
- 첨부 APK 재조회 SHA-256 e8cb6c70216be904f7f597c4ab5963a3cefe93c3aa8f8ec40701d6556c77ff70, ZIP 1012 entries, CRC 정상. 읽기 전용 로컬 readelf -W -l -d 검사, APK를 실행하지 않음. 전체 ELF 84개: Android lib ARM64 36개, assets ARM64 40개/x86_64 5개/i386 3개. assets .so 24개, 기타 ELF 24개. readelf 오류 0, 실행 가능한 GNU_STACK 0, RWX LOAD 0, TEXTREL 태그 0. DT_NEEDED 고유 이름 95개. 모든 .so가 ELF 형식. 정적 헤더/동적 태그 검사이며 동작 분석, CVE 검증, 안전성 보증이 아님.
- 공식 cdff94e72c45da50af43bbceff28effaf0179caf와 첨부 소스 d8c84a5faec188c4c3d2cbf61df8b234495a1668의 app/build.gradle 비교: 기존 직접 의존성 선언 26줄 공통, 삭제 0, 추가 5줄 (:ai-core, ML Kit text-recognition/Chinese/Japanese 16.0.1, opt-in MediaPipe tasks-genai 0.10.35). OCR APK에 libmlkit_google_ocr_pipeline.so 존재. Gradle 선언과 실제 전이 의존성의 출처/해시 검증은 구분. 실험 로컬 AI 기본 비활성이라는 기존 설정 유지. CI job 140915109409 로그에는 ZIP artifact 15255820290 업로드 크기 105546315 확인, 첨부 APK 내부 해시와 같은지 증명할 원본 파일 해시 로그는 찾지 못함.
- 다음: 신뢰 원본 inventory 및 APK 내부 해시 대조, SBOM/전이 의존성 및 네이티브 provenance 검토, 실제 위험 발견 시 안전성 개선과 기능 회귀, 공식 보안 검토. D01 차단/D02-D08 미검증. 앱 소스/서명/빌드 변경 없음. 할당량 조회 불가로 인계 갱신.

### 설치 차단 후속 — 원본 빌드 산출물 동일성 검증 완료
- Actions 46124010382에서 APK artifact 15255820290 및 inventory artifact 15254459803을 실제 다운로드하여 읽기 전용 검사. ZIP SHA-256 각각 fb527aa8335280c83486b6242cb7830f1910b3d3c1a0451002462f94f1f195e3 / 5a4c7ecbd112143b56d6516061b72891f657e049aade68b054f28478a8278749, GitHub digest와 일치; 양쪽 ZIP CRC 정상. 내부 APK 105546171 bytes, SHA-256 e8cb6c70216be904f7f597c4ab5963a3cefe93c3aa8f8ec40701d6556c77ff70, 이전 사용자 첨부 해시 및 inventory apk-sha256.txt와 일치. 내부 APK CRC 정상, 1012개 파일 전부 inventory SHA-256 일치, 누락/추가/불일치 0. source-commit.txt d8c84a5faec188c4c3d2cbf61df8b234495a1668 일치. CI signature.txt v1/v2/v3 true, signer 1명 공개 테스트 인증서; 로컬 독립 apksigner 재검증은 도구 부재로 미수행.
- official-comparison.json 추가 권한 0 확인. 별도 inventory baseline 비교 added 410, changed 32, removed 0, review_required 51, native added libmlkit_google_ocr_pipeline.so 1개, changed lib/ 0; 비교 기준이 다른 공식 비교 보고서와 혼동 금지. AndroidX 및 Kotlin 버전 메타데이터 확인, 완전한 SBOM 및 CVE 검사 아님. 로컬 osv-scanner/trivy/grype 부재로 취약점 검증 미완료. 다음: 의존성 해석 및 SBOM/공개 취약점 검증, 네이티브 출처 검토, 공식 보안 검토. 설치 차단 원인 미확정. D01 차단/D02–D08 미검증. 보호 우회/앱 코드/서명/빌드 변경 없음. 잔여 할당량 조회 불가로 이 체크포인트 저장.

### 설치 차단 후속 — 빌드 공급망 무결성 강화
- 원본 빌드 d8c84a5faec188c4c3d2cbf61df8b234495a1668의 settings.gradle, app/build.gradle, ai-core/build.gradle, build.gradle, wrapper 및 Cargo.lock 확인. Rust lock 189 packages 중 registry 188개 모두 checksum 존재, git 의존성 0. Gradle google/Maven Central/JitPack 사용, 프로젝트별 저장소 금지, 조건부 로컬 Robolectric 저장소는 단일 버전 제한. gradle/verification-metadata.xml 조회 404. 직접 선언만으로 전이 의존성의 취약점 부재를 단정하지 않는다.
- 로컬 원본 ZIP 및 APK SHA-256/CRC를 재검사하여 직전 기록 재확인. Gradle/OSV scanner/cargo-audit 실행 파일은 PATH에서 확인되지 않았다.
- 작업 브랜치 커밋 b089f3dc8824ff5f5d9e8daa736f20af80be888a: gradle/wrapper/gradle-wrapper.properties에 기존 8.10.2-all.zip의 공식 SHA-256 2ab88d6de2c23e6adae7363ae6e29cbdd2a709e992929b48b6530fd0c7133bd6 추가. 출처 https://gradle.org/release-checksums/ (8.10.2 Complete ZIP). 기존 URL, 버전 및 CRLF 유지. 원격 내용 재조회 일치. 실제 Gradle 신규 다운로드 및 CI 검증은 미수행. 앱 코드, 서명, 권한, 보안 설정은 변경하지 않았다. 설치 차단 원인과 별개의 일반적인 빌드 공급망 개선이다.
- 다음: 신뢰된 빌드 환경의 resolved dependency graph 및 SBOM, 공식 출처 대조 후 verification metadata 검토, 공개 취약점 검사 및 결과 검증. 단순 체크섬 추가에 대한 APK 전체 재빌드는 불필요하며 차단된 기존 APK를 실행하지 않는다. D01 차단/D02–D08 미검증. 할당량 조회 불가로 단계별 저장.

### 설치 차단 후속 — Rust 잠금 파일 SBOM 확보
- 기존 APK 소스 d8c84a5faec188c4c3d2cbf61df8b234495a1668의 app/src/main/rust/stores/Cargo.lock (blob 2fac37c5aa822698617c14fa23f2370249092258)을 실제 읽어 CycloneDX 1.5 JSON 생성. docs/security/rust-lock-d8c84a5.cdx.json, 커밋 520bcad5288a18b545c8f99e6ef6a88e0c998bad. 원격 재조회하여 생성 내용과 동일함 및 JSON 파싱 성공 확인.
- 외부 crates.io 패키지 188개, 로컬 root 포함 189개 dependency nodes, 407 edges. 이름/버전/외부 체크섬 형식/고유 ID 확인, 모든 edge는 이름 및 필요시 버전으로 정확히 하나의 node에 해석. 모호하거나 누락된 참조 0. Cargo.lock 기재 SHA-256을 사용하였으며 실제 crate 다운로드 및 별도 해시 검증은 하지 않았다. 전체 target 및 build/test 의존성을 포함하는 잠금 파일 기준이며 Android APK에 실제 포함된 패키지 목록과 동일하다는 주장은 하지 않는다. CycloneDX 공식 schema validator 및 공개 CVE 조회 미수행.
- 이전 Gradle 8.10.2-all checksum 값은 공식 https://gradle.org/release-checksums/ 에서 재확인 일치. 다음: OCR=true/localAI=false 구성의 Gradle releaseRuntimeClasspath 해석 결과 및 아티팩트 해시 확보, Gradle/native SBOM과 공개 취약점 검사, 보안 검토. 현재 설치 차단 원인 미확정, D01 차단/D02–D08 미검증. APK 실행/재서명/권한 변경/전체 빌드 없음. 할당량 수치 조회 불가로 단계별 저장.

### 설치 차단 후속 — Gradle 런타임 인벤토리 도구 추가
- tools/ci/gradle-runtime-inventory.init.gradle 신규 커밋 68ddaabdeb2f25105f4c91e35e5da3a701fd883c, 원격 내용 동일 확인. :app:releaseRuntimeClasspath의 실제 선택 component/edge 및 외부 Maven artifact 이름·바이트·SHA-256을 JSON으로 기록하며 미해결 의존성/빈 결과/알 수 없는 참조는 실패 처리하도록 작성. OCR=true/localAI=false를 명시하고 다른 Gradle task와 동시 실행하지 않도록 검사. 기존 앱/빌드/보호 설정 변경 없음.
- 신뢰 가능한 로컬 SDK/JDK/Gradle 환경에서 단독 실행할 명령: ./gradlew --no-configuration-cache --console=plain -I tools/ci/gradle-runtime-inventory.init.gradle -PexperimentalImageOcr=true -PexperimentalLocalAi=false -PskipRust=true :app:auditReleaseRuntimeInventory. 결과 app/build/reports/security/release-runtime-inventory.json. 기존 CI 환경의 pack 요구를 우회하지 않는다. 실제 실행 시 Gradle/Android SDK 및 필요한 소스 준비가 선행되어야 한다. 이 환경 PATH에 Gradle/Groovy 없음(java 존재), 실제 실행·컴파일·CI 검증 미수행. 결과 파일은 아직 없으며 전이 의존성 목록 확보 완료로 판정하지 않는다. 현재 원격 도구에 push run 전체 목록/dispatch 기능 없음. 이후 검증 환경에서 실행하여 문제 수정 후 원본 APK와 비교; 후속 소스에서 재해석한 graph가 원본 빌드와 같다고 단정하지 않는다.
- 로컬 원본 artifact 내부 APK 해시 e8cb6c70216be904f7f597c4ab5963a3cefe93c3aa8f8ec40701d6556c77ff70 재확인, META-INF/*.version 63개 읽기 전용 추출. 버전 형태 62개, androidx.arch.core_core-runtime 1개는 버전 대신 Gradle task property 문자열이므로 별도 확인 필요. kotlinx_coroutines_core/android 1.9.0(직접 선언 Android 1.7.3와 차이), camera 1.4.2, webkit 1.12.1, Compose UI/runtime 1.6.1 확인. 실제 APK 일부 메타데이터에 한하며 전체 SBOM 또는 악성 여부 판단 아님.
- Gradle 공식 8.10.2-all 체크섬 https://gradle.org/release-checksums/ 현 세션 재확인 일치. 취약점 조회 및 원본 Gradle graph 미완료. D01 차단/D02-D08 미검증. 재빌드/서명/설치/보안 설정 변경 없음. 할당량 수치 조회 불가로 단계별 기록.

### 설치 차단 후속 — 별도 Gradle 감사 CI 연결
- 성공 빌드 46124010382의 packs artifact 15255309103을 실제 다운로드해 로컬 Python으로 SHA-256 6fea4d5864fda57b2a2470bccb5436115206d37f1768a5cdc8ee64377d1bffd3 및 ZIP CRC 정상 확인. 정확히 7개 tar.zst 파일(comet/directaudio/powervr/butler/proot/tracking/xbox), 중복 없음. 내부 실행 또는 tar 해제 없음.
- .github/workflows/ai-gradle-runtime-audit.yml 신규 커밋 fc5570398fa56919a5377c90faa8b036ebc8427a, 원격 내용 일치 확인. 개발 브랜치의 감사 관련 경로 push에만 연결, contents/actions read, checkout credentials 비보존, 성공 run/source 및 packs ZIP digest 고정, 안전한 정해진 이름만 신규 파일로 복사. 기존 CI pack 존재 요구를 유지하고 APK assemble/package 및 설치 명령 없이 JDK17/SDK34에서 standalone inventory 실행하도록 설정. 결과 JSON의 sourceCommit, trackedTreeClean, configuration, profile 검사 및 별도 artifact upload. 원본 APK의 graph가 아닌 현 감사 소스의 재해석 결과로 취급. 기존 build.yml, 앱 코드, 키 및 보호 설정 변경 없음.
- CI 정의 push 커밋 저장 완료. 연결 도구에서 push run 목록 조회/dispatch를 지원하지 않아 실제 실행 ID, 상태, 성공, 결과 artifact는 아직 확인하지 못했다. 다음: Actions의 AI Gradle runtime audit 실행 결과와 로그 확인, 실패 시 원인 수정; 성공 시 JSON 및 그래프 검증, 취약점 검사. APK 재빌드/설치 없음. 설치 차단 미해결, D01 차단/D02-D08 미검증. 할당량 조회 불가로 체크포인트 저장.

### 설치 차단 후속 — RustSec 취약점 감사 CI 추가
- Gradle 감사 커밋 fc5570398fa56919a5377c90faa8b036ebc8427a의 combined status 및 PR용 workflow 조회 모두 빈 목록. 이는 CI 실행 여부나 성공을 증명하지 않는다. push run ID/결과/Gradle 인벤토리 미확인 상태 유지.
- 로컬 PATH에서 cargo, cargo-audit, osv-scanner 미발견. 공식 RustSec cargo-audit 사용 문서 및 0.23.0 버전 문서 확인(https://rustsec.org/, https://docs.rs/crate/cargo-audit/0.23.0). .github/workflows/ai-rust-dependency-audit.yml 신규 커밋 bf191dca039bf663c4b921c981accdc9b7b820f7, 원격 파일 재조회 일치. 개발 브랜치 전용 push 감사 workflow로 contents:read, checkout credentials 비보존. 원본 d8c84a5의 Cargo.lock blob 2fac37c5aa822698617c14fa23f2370249092258 일치 확인 후 격리된 임시 디렉터리에 복사, cargo-audit 0.23.0 --locked 설치 및 공식 RustSec 감사 JSON/종료코드/스캐너 버전/lock SHA256 기록. 앱 프로젝트 빌드나 패키지 실행 없이 lockfile 감사만 수행하도록 정의. 결과 실패/경고를 숨기지 않고 artifact 저장하도록 작성. 실제 스캐너 설치/실행 및 취약점 결과는 아직 미확인.
- 다음: Actions에서 AI Rust dependency audit 및 AI Gradle runtime audit의 실행 ID, 로그, artifact 확인. RustSec DB 시점/감사 경고 및 실제 영향 검토, 필요한 의존성 수정과 회귀 검증. Gradle 그래프 및 native 취약점 검증 별도. 설치 차단 원인 미확정, D01 차단/D02-D08 미검증. APK/앱 코드/서명/보안 설정 변경 없음. 할당량 조회 불가로 단계별 체크포인트 저장.

### 설치 차단 후속 — 공개 RustSec 권고 확인 및 수정 후보 CI
- 기존 Gradle/Rust 감사 커밋의 combined status 조회는 빈 목록. push CI 실행 ID와 결과는 여전히 미확인. 로컬 PATH에 java만 확인되고 cargo/cargo-audit/Gradle/gh 없음. 실행되지 않은 검사를 통과로 판단하지 않는다.
- 원본 Cargo.lock/SBOM과 공식 RustSec 권고 직접 대조: rustls 0.23.40 (RUSTSEC-2026-0285/0346/0348/0349, 수정판 0.23.46), rustls-webpki 0.103.13 (RUSTSEC-2026-0382, 수정판 0.103.16), webpki-roots 1.0.7 (RUSTSEC-2026-0381, 수정판 1.0.10), tokio 1.52.3 (RUSTSEC-2026-0386, I/O unsound 경고, 수정판 1.53.3). 출처 https://rustsec.org/advisories/ 의 각 ID. 실제 사용 기능/활성 feature/실행 환경의 영향 및 설치 차단과의 인과관계 미확인. 전체 취약점 검사 결과 아님.
- Cargo.toml의 reqwest 0.12 rustls-tls/gzip 및 tokio 1 rt/net/time/sync 선언 확인. .github/workflows/ai-rust-security-update-candidate.yml 추가, 커밋 98f9049338573e9d9e07df03397ec33399404ab7, 원격 재조회 일치. 원본 lock blob 고정, CI에서 Cargo 공식 resolver로 네 패키지의 지정 수정판 후보 생성, 선택 버전 및 registry checksum 존재 검증, 후보 diff/해시 기록, 기존 cargo test --locked 및 RustSec 재감사, 실패 포함 artifact 보존. 읽기 전용 토큰, APK 빌드/배포/자동 커밋 없음. Cargo.lock/Cargo.toml 실제 원격 변경 없음. 실행/테스트 및 후보 해결 가능성 미확인.
- 다음: GitHub Actions에서 세 감사 작업의 실제 실행 URL/ID 및 artifact 확인. 도구에서 push 목록을 얻지 못하면 사용자가 Actions 링크를 제공할 필요가 있다. 후보 lock의 변경 전체/출처/해시/테스트 및 신규 경고 검토 후에만 개발 브랜치에 반영하고 기존 Android/네이티브 회귀 및 보안 검증을 진행. 현재 D01 차단, D02-D08 미검증. 앱 코드/서명/권한/설치 설정 변경, APK 재빌드 없음. 잔여 할당량 조회 불가로 원격 체크포인트 갱신.

### 감사 실행 결과 및 Gradle 정렬 수정
- 브랜치 push 실행은 GitHub REST `actions/runs?branch=ai-independent-apk-verification-next`로 조회 가능. 원본 Rust 감사 46130601837은 취약점 15건, 수정 후보 46130873495는 호스트 테스트 171/171 통과, 취약점 9건으로 실패. 후보 lock 적용 보류.
- Gradle 46130511929 실패 원인은 init script 35행의 ArrayList 비교. fd4dc5bd4038083294f0a28fed2c340254da226c에서 의존성 및 파일 정렬을 필드별 비교로 수정. 재실행 결과 확인 중. 할당량 조회 불가. 설치 차단 원인 미확정.

- 원본 및 첫 후보 RustSec ZIP을 내려받아 GitHub 게시 SHA-256 일치 확인. 잔여 9건은 quinn-proto 7건, quinn-udp 및 url 각 1건. 감사 JSON의 수정 범위에 맞춰 dd34e1dca978382fb489171ed442ecdb3f8fc59b에서 후보 버전을 각각 0.11.19, 0.5.16, 2.5.9로 확장. Rust 실행 46138338849, Gradle 실행 46138284330 진행 중. 앱 lock 적용 전.

- Gradle 재실행 46138284330 성공. artifact 15260636244 ZIP 게시 해시 일치, JSON source fd4dc5b. 구성요소 167, 관계 790, 파일 145개. 그래프 참조 및 해시 형식 재검사 통과. Maven 좌표 165개를 OSV querybatch로 조회: guava 27.0.1-android 3건, protobuf-javalite 4.26.1 1건, commons-lang3 3.16.0 1건, bcpkix-jdk18on 1.79 1건, bcprov-jdk18on 1.79 5건(총 11건). 현 감사 소스 profile 기준. 원본 APK 내 도달성 및 설치 차단과 인과관계는 별도.

- Android 전이 경로는 MediaPipe→Guava/Protobuf, commons-compress→commons-lang3, kadb-android→Bouncy Castle로 확인. 8c6356e에서 Android용 Guava 33.7.2-android, protobuf-javalite 4.28.2, commons-lang3 3.18.0, bcpkix 및 bcprov 1.85로 최소 버전 제약 추가. 5개 Maven POM 응답 및 후보 좌표 OSV 결과 빈 목록 확인. 실제 재해석 Gradle 46138493075, 변경 파일 자동 재검사 07cccc1. 릴리스 도구 CI 46138491132 성공. 전체 Android 회귀는 별도.

- Rust 수정 후보 46138338849 성공, artifact 15261255414 및 원본/후보 lock 해시 확인. RustSec 취약점 0 경고 0, 호스트 171/171 통과. registry 출처, 기존 버전 체크섬 보존, diff 검토 후 lock SHA-256 b9de40e2a90f7d02f41a0720850e01cbbe070b85f9342ec200461f7c190732a2를 437c35ea0c89e5f0e4b2a4dc4d26b7d02ad67c6f에 반영. 원격 blob 6ea301ff 일치. Gradle 46138493075 성공, 164 Maven 좌표 및 파일 144개, 대상 5개 버전 일치. 공개 OSV Maven DB ZIP(d55fcc55fda1605f26bdd0a732d0cbb69532e5f8ad35c1721ee4f662e9168ee2)을 로컬에서 Maven ComparableVersion으로 대조해 원본 11건 재현, 수정 후 0건. 기기 보호 차단 원인 미확정. 승인된 개발 빌드 브랜치 d8c84a5에서 437c35e로 비강제 fast-forward. 빌드 46138753883 결과 확인 필요.

- 7b85899에서 향후 Cargo.lock 변경 때마다 해당 커밋의 Git blob을 RustSec으로 검사하도록 연결. 기존 기준판과 후보판 보고서는 각 Actions 실행에 보존. 전체 빌드 46138753883의 Rust 호스트·Python/네이티브·Xbox·컴포넌트 준비 통과, Android job 진행 중.

- 전체 빌드 46138753883에서 Rust 171/171, Python 2162 통과/50 skip, 서명 도구 5/5 통과 후 Android mergeReleaseJavaResource 실패. Bouncy Castle 1.85 세 JAR의 META-INF/LICENSE.md 충돌 확인. fc57f72에서 해당 텍스트만 병합해 각 고지 보존. 비강제 빌드 브랜치 통합, 후속 전체 빌드 46139567549. 별도 실제 커밋 lock RustSec 46138989765 취약점 및 경고 0 확인.

- fc57f72의 Gradle 감사 46139564677 및 릴리스 도구 46139564650 성공. 이전 검사와 해석 그래프/파일 해시 동일. 빌드 46139567549 APK 패키징 단계 통과 후 Android 단위 테스트 진행 중. inventory 15260609118에서 라이선스 3513바이트가 원본 JAR 3개의 1171바이트 전문 결합과 일치함을 SHA-256으로 확인. 기존 성공판과 권한 목록 일치.

- 전체 빌드 46139567549 성공, 필수 job 9/9, 공식 배포 4 skip. Android 이전 성공판과 동일한 4303개 테스트 전부 통과. APK artifact 15262040627 (ZIP SHA-256 025601fc7965048da4f658f9ecf76c58b3cb89b80a8061a400d177d127a7245f), 내부 APK 106341033 bytes / 8c10d68b3a9e9e48b1caab45299ffda436f2cb18a03577f82ff6e959b10889b6. 1015개 항목의 해시 및 크기 전수 대조, 권한 목록 이전판과 동일, ARM64 store 엔진 변경 확인. 별도 CI에서 이 APK의 인증서 및 패키지 재검증 진행. 개인 키 서명 및 기기 D01 미확인.

- 독립 APK 검증 46141568463 성공. fc57f72 빌드 APK를 별도 러너에서 다시 다운로드해 해시 고정, apksigner v2/v3, 단일 개발 테스트 인증서 및 aapt 패키지 com.droiddeck.launcher.ai 확인. 새 APK의 실기 설치 차단 해소 여부와 D02~D08는 아직 미검증. 다음 단계는 소유자 관리 배포 키로 로컬 서명 및 보호 설정 유지 상태에서 S23+ 설치 결과 확인.

### 소유자 서명 전 검증 및 실기 문서
- 711379f에서 기존 독립 CI를 저장소의 verify-development-apk.py와 연결. 빌드 46139567549 APK와 인벤토리 ZIP의 고정 해시, 원본 소스, APK 해시, 모든 항목, 실제 패키지/versionCode 19 및 서명을 확인한다. 새 실행 46141798512 진행 중. 3c2d093에서 실기 문서 맨 위와 실제 서명 안내의 오래된 APK 참조를 최신 빌드로 교체. 할당량 조회 불가로 단계별 기록. APK 재빌드 불필요. 개인 키 및 실기는 소유자 환경 필요.
- 독립 검증 46141798512 완료(success). 실제 SDK 도구와 고정 아티팩트로 검증한 보고서 확인. 원격 인계 기준은 이 실행. 다음은 소유자 로컬 서명 및 Galaxy S23+에서 보호 설정을 유지한 D01 확인.

### 차단 후 최소 권한 수정 및 검토용 빌드
- fc57f72는 격리 대상이며 소유자 서명 및 실기 안내 보류. 독립판이 사용하지 않는 Android 앱 설치 권한 제거, 런처의 앱 삭제 요청과 메뉴 제거, 시스템 앱 정보 경로 유지. 라이브러리가 선언해도 두 권한을 병합 때 제거하며 실제 출력 APK 권한도 CI에서 검사. release 손 추적 진단의 JPEG 및 좌표 기록 경로를 막고 debug 명시적 플래그 방식 유지.
- 개발 빌드는 내부 회귀 검토용. 차단 원인 및 공급자 판정 미확정. 실기 설치/배포 보류. 저장소·접근성·마이크·네이티브 및 공급자 검토 필요. 할당량 조회 불가로 단계별 갱신.

- 1340f092 개발 브랜치 및 검토 빌드 46200390949. 소스 회귀 3/3 로컬 통과. 실제 패키징 및 Android 결과 대기. 소스에서 마이크 세션 설정 기본 false, 음성 입력에 별도 권한 요청 확인. 저장소 크기 순회는 lstat로 개별 심볼릭 링크를 구분한다. 접근성 듀얼 화면 감시는 지원 모델·SDK에서 활성화되며 외부 화면 앱 패키지명을 logcat에 출력하는 항목 발견. 저장소 쓰기/실기 개인정보 및 공급자 판정 미검증.

- 차단된 fc57f72 해시의 로컬 서명을 거부하는 회귀 포함 AI release tool tests 46200567179 성공. AI_SECURITY_REVIEW.md에 권한 축소와 마이크·저장소·접근성 코드 검토 범위 및 미검증 항목 기록. 앱 빌드 46200390949의 원본 APK 권한/테스트 결과 확인 중.

- 46200390949 패키징 통과. APK 인벤토리 15285775838 ZIP SHA-256 확인, 소스 1340f092. fc57f72의 실제 aapt 권한 목록과 비교해 REQUEST_INSTALL_PACKAGES와 REQUEST_DELETE_PACKAGES 두 개만 제거, 신규 0. v2/v3 true. CI 인벤토리상 APK SHA-256 a810b62659f34abb90eb5756c3f18e1ace550c1c45f9314f2e0f613a3d31577d. Android 단위 테스트 진행 중.

- 46200390949 최종 성공(필수 9개 성공, 공식 배포 4개 생략). unit-test-results 15285891831 XML을 이전판과 직접 비교: 동일 테스트 4303/4303 통과, 실패·누락·중복·skip 0. droiddeck-apk 15285569969 내부 APK SHA-256 a810b62659f34abb90eb5756c3f18e1ace550c1c45f9314f2e0f613a3d31577d 및 1015개 파일의 해시를 인벤토리와 대조 완료. 새 후보는 보안 검토용, 실기 승인 없음. 기기 차단 원인과 공급자 검토, 광범위한 저장소·접근성·네이티브 검토는 미완료.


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


### Android 17 compatibility and proot reproduction (2026-11-29 KST)
- CI 46206965058 completed successfully, both clean runners (jobs 141171763875 and 141171764008) reported binary_cache_used=false and matches_historical=true for both native members at fixed source 1340f092 and NDK 30.0.16248370. Hashes match previous review build exactly. This supports reproducibility of the historical native outputs, not an absence of defects or malware, not an explanation of the exact difference from the older upstream build, and not device acceptance.
- User reported Galaxy S23+ SM-S916N, 8 GB, Android 17/API 37, One UI 9.0, Knox 3.14/API 41, SELinux Enforcing. Treat as reported device environment, not test results. Current app compileSdk 34/minSdk 26/targetSdk 28; do not change target SDK merely to influence installation detection. Android 17 all-app changes include memory limits; official documentation https://developer.android.com/about/versions/17/behavior-changes-all identifies MemoryLimiter:AnonSwap in ApplicationExitInfo description with REASON_OTHER. Added distinct local log advice for this marker (5bb09b5), plus regression for separate and combined LOW_MEMORY signals (ebb9f72). This is read-only supplied-log text matching, not direct OS exit-history collection or a diagnosis of prior RE7 failure. New test execution not yet verified. No changes to memory enforcement, signatures, permissions, executable native components, security protection or APK. Device acceptance still blocked; maintain quarantine and official security review.
- Device testing should distinguish platform Android compatibility from Samsung Knox/One UI behavior, preserve default security settings, record install error verbatim without repeated attempts on rejected artifacts, and verify game memory limits, same-profile networking, storage consent and foreground lifecycle only after approval. No real-device or API 37 emulator tests performed. Quota unavailable; checkpoint saved.


### Android 17 audio compatibility review (2026-11-29 KST)
- CI 46207247605/job 141172658503 completed successfully; original JUnit log reports OK (139 tests), including the new memory limiter test. Host tests only, not API 37 device results.
- Official Android 17 all-app behavior changes include background audio hardening; https://developer.android.com/about/versions/17/behavior-changes-all. SessionService starts foreground notification before session audio setup, and startAudio uses a microphone preference plus RECORD_AUDIO permission. These source observations do not establish lifecycle correctness on One UI 9.0. PulseAudioComponent reports AAudio disconnection and failed DirectAudio/AAudio fallback; pactl output read precedes timeout wait, so its nominal timeout may not bound the whole call (not fixed in this checkpoint). Native audio lifecycle and mic cleanup still need review. Local network permission change applies to target API 37+, not automatically to current target 28; no target SDK changes made.
- LocalGameAdvisor recognizes AAUDIO_ERROR_DISCONNECTED, AUDIOFOCUS_REQUEST_FAILED, and the existing AAudio fallback failure marker independently from memory errors (ae0a9ce); added regression in GamePatchTest (1cb16d7). This is supplied-log diagnosis only; no platform policy or audio playback behavior modified. New test run not yet verified. No new APK, security protection or signing changes. Real device acceptance remains pending; quarantined build stays on hold. Quota unavailable; checkpoint saved.


### Bounded audio control response (2026-11-29 KST)
- Actual audio-diagnostic JVM CI 46207398617/job 141173134644 completed success, original log OK (140 tests).
- PulseAudioComponent.pactl previously read stdout to EOF before its five-second wait, allowing an indefinitely open pipe and unbounded memory use. New package-private BoundedProcessOutput.java (4c1ae2e) drains on a daemon reader, caps retained output to 256 KiB at the pactl call site (6c4bea8), uses a shared monotonic deadline for read and process termination, returns null on timeout/nonzero exit/oversize and attempts cleanup of the owned control process. No platform audio, microphone permission, security policy or native binary changes. Process startup and OS process destruction themselves are not covered by a strict real-time guarantee; a pathological uninterruptible pipe may leave a daemon reader until the OS closes it. No claim that this fixes the observed RE7 problem.
- Four host regression methods in BoundedProcessOutputTest.java (6d96742) cover successful/empty/nonzero output, cap, blocked pipe and EOF before process termination. Source-check workflow (a99fe96) includes focused test and change filters. Actual new test/Android compile results not verified yet. Next: inspect focused test and source compile CI, review guard lifecycle across stop/restart, continue accessibility/shared storage and native dependency provenance. No APK built or distributed; previous quarantine and normal device acceptance requirement remain. Quota unavailable; handover updated.


### PulseAudio sink guard lifecycle (2026-11-29 KST)
- Prior bounded-output source check 46207611252/job 141173800279 started, source compile in progress at inspection; targeted tests not yet verified.
- PulseAudioComponent previously used the current pid in its asynchronous fallback guard without a guard identity, so a previous guard could continue after a stop/restart. Commit df564a93a1bd663d15e7962aef96c96376b471ee serializes start/stop per component instance, tracks the guard thread, invalidates and interrupts it before stopping the daemon, attempts to terminate its owned pactl client, and checks the active guard identity before launching commands under the same monitor and accepting results. A previous guard's cleanup only clears its own thread/client identity. This reduces stale guard work within one component; it does not guarantee cancellation of commands already received by the audio server, cross-instance coordination, suspend-client lifetime, or OS-level process termination. Added interruption/cancellation host regression to BoundedProcessOutputTest (996c970ba1e932be17b52b5f49141bd27d3513e2); this tests collector interruption, not the full Android guard lifecycle.
- Actual source-check runs 46207708108 and 46207720749 in progress at inspection. No new tests counted as passed. Next: check all three source-check outcomes, validate repeated stop/start and suspend lifecycle on approved test environment, review native/shared-storage and accessibility. No APK built for distribution, no permission/signing/platform protection changes. Quarantined build remains on hold. Quota unavailable; handover saved.


### Accessibility data minimization (2026-11-29 KST)
- Earlier Android source checks 46207611252, 46207708108, 46207720749 were still compiling at inspection; no new tests counted as passed.
- Reviewed HomeButtonService, BottomScreenGuests and home_button_service.xml. The watcher is limited by existing model/SDK predicates to supported dual-screen devices; the window-content capability remains declared for that feature. Source previously retained a display-to-app-package map and emitted those package names to logcat. Commit bd77cb0a22aaf196367c052ef55fcb2e53101645 keeps only occupied display IDs for the ongoing holder state, logs only occupancy count, filters event arrivals to built-in secondary displays and clears transient state on stop, with stopped checks and stale display pruning. Temporary package identities are still used locally for window classification; this is not a removal of all accessibility data access or a complete runtime privacy proof. No accessibility grant, manifest capability, signing, platform protection or detection policy modified. This is privacy data minimization, not a response to classifier internals.
- Added assertions for reported SM-S916N/Galaxy S23+ on API 37 to existing model predicate test (f04a76605e5849bf5bfca89b58dc8b96bbe983f4); focused source-check CI now includes BottomScreenGuestsTest (964985ab0042663c078a2b2396bda3614d9e8631). New source compile/test results and service lifecycle on device are unverified. Next: inspect actual CI results, evaluate consent/lifecycle and shared-storage boundaries, continue native provenance review. Quarantined APK remains on hold, no new APK distribution. Quota unavailable; checkpoint saved.


### Accessibility input lifecycle (2026-11-29 KST)
- Reviewed HomeButtonService.kt and SystemKeyCaptureTest.kt. Existing key capture retained pressed events across accessibility interruption/unbind and owner replacement unless explicitly detached. Commit 91c8f3b04ff202b620eab9f90704eb9eaa2f7d3a factors releaseHeld, releases outstanding guest keys before owner changes and on interrupt/unbind/destroy, clears retained key events before delivery, and avoids duplicate input-device-listener registration; listener is unregistered on unbind/destroy. No changes to which key combinations are captured, permissions, service capabilities, or platform protections. This does not establish complete service lifecycle or input privacy behavior on real devices. Added two host/Robolectric tests (42b1990be21666a86ad4a8e82c1f85b42f7632ce) covering idempotent release and owner replacement; focused CI filters and test selections updated (30879e3aa5f377c47446c9e560ef102095f9332a).
- Actual run list: prior checks 46207611252, 46207708108, 46207720749, 46207849908 in progress, new check 46207977401 queued. No new passing results claimed. Most recent verified targeted JVM tests 140/140 remain separate. Next inspect newest CI outcomes before further input/audio modifications, then address remaining shared-storage and native dependency review. No new APK or changes to signing/detection/security settings; quarantine and ordinary device acceptance requirement retained. Quota unavailable; checkpoint saved.


### File copy enumeration failure and verified audio control (2026-11-29 KST)
- Actual CI 46207611252/job 141173800279 completed success. Original log shows BUILD SUCCESSFUL for standard compile, focused FileOps and BoundedProcessOutputTest, and optional inference adapter compile; ARM64/license inspection also succeeded. Individual test counts were not confirmed. This validates the earlier bounded-output revision only, not later guard/accessibility/storage changes.
- Reviewed StorageRoots, FolderUsage and FileOps plus existing FileOps tests. FileOps recursive copy previously treated src.list()==null as success and accepted an empty source directory over an existing regular file. In copy-based move this could falsely indicate successful copying and allow subsequent deletion attempts. Commit 1756d7d5095adfaa9419befc482b7324b8af0ca7 explicitly rejects failed enumeration and existing non-directory destinations before creating destination directories; preserves ordinary empty-folder and existing symlink behavior. Regression tests d431a1ebaf1ee2ba908894619744be708b430301 cover unreadable listing, move fallback preserving both source/destination, and empty directory versus regular file. This is not full transactional recursive copy or protection against arbitrary concurrent path changes; caller-specific shared storage boundaries remain unresolved.
- Source checks 46208065739 and 46208081426 started; 46207708108, 46207720749, 46207849908, 46207977401 still in progress at run-list inspection. New tests not yet verified. No APK built or distributed, no signatures or protection settings changed. Quarantined build and normal acceptance requirements unchanged. Next check outstanding CI results and fix failures before expanding modifications, continue shared-storage caller and native dependency provenance review. Quota unavailable; checkpoint saved.


### File manager typed-name boundaries and CI status (2026-11-29 KST)
- Android source checks 46207708108 and 46207720749 both completed successfully; original logs confirm standard compilation, selected FileOps/audio tests, optional inference compilation and ARM64/license inspection. Individual test counts not separately confirmed. No real-device lifecycle proof.
- Accessibility check 46207849908/job 141174560526 compiled successfully but failed before tests because Maven Central returned HTTP 429 downloading org.robolectric:nativeruntime-dist-compat:1.0.18. Do not count its tests as failed assertions or passed. Other checks still running; do not relax dependency verification or change versions to work around rate limits. Latest integrated check 46208255676 in progress, alongside 46208245170, 46208216636, 46208081426, 46208065739 and 46207977401. Check these before triggering additional Android CI; consider ordinary rerun after transient rate limit subsides.
- Reviewed FileManagerScreen rename and create-folder callers. Previously typed names only had a blank check and renameTo could replace an existing dangling symlink; mkdirs could interpret input as a path. Added single-entry name validation, rename without replacement, and single-directory creation in FileOps (a36227fb01b684f944e5211f9d7a743ab4dc0041); connected UI with existing error messages and NOFOLLOW_LINKS conflict checks (92a387ded51c287c6666c9b5560fdf90380c0672). Added two regression tests for invalid names, preservation of existing files, and valid Korean names (17205fe24bd01f8af18eca5b1098391eaa83035c). Source CI filter now includes FileManagerScreen (f48b23aa5b1428d89177f3a33025851d0d554274). New tests and device behavior are not verified; parent symlinks/concurrent filesystem mutations and general shared-storage boundaries are not fully addressed. No APK built or distributed, signing and protection settings unchanged, quarantine remains. Next: inspect outstanding integrated CI and fix actual failures; continue native dependency and storage review. Quota unavailable; checkpoint saved.


### Syncthing independent provenance and successful accessibility CI (2026-11-29 KST)
- Actual Android check 46207977401/job 141174942915 completed success. Original logs confirm BUILD SUCCESSFUL for standard compile, selected file/audio/BottomScreenGuests/SystemKeyCapture/SystemKeyCaptureHeldKeys tests, optional inference compile and ARM64/license inspection. Earlier 46207849908 remains an infrastructure failure (Maven HTTP 429), not a passing result. Newer file-manager checks 46208065739, 46208081426, 46208216636, 46208245170, 46208255676 remained in progress at inspection. Individual counts and actual-device behavior not verified.
- Historical review build job 141151662019 logs confirm Syncthing outer submodule f8819078e7dec1e8a954eec839febd9f7385294e, nested d6d0181f7d466381c4b39ec8fd944c364f939b32, NDK 30.0.16248370 and binary cache hit. Read exact outer submodule TOML (blob aafa3804d1bc8117133ee115ed0206f1ed06e844): Go 1.27.1 and app version 2.1.7.0. Builder blob ca9338eb622ace561bda38c1822f9aee0506e7f8.
- Created read-only .github/workflows/ai-syncthing-provenance-audit.yml (4e244c5ecc539adb1722a9ed78d6265c80031a42, verified blob 69eeed3cda4d8fe9f92d0454a4e7634a8419faa8). It verifies historical ZIP and APK hashes before reading the Syncthing member, checks source/submodule/toolchain pins, uses fresh Go caches and module checksum verification, compares clean build output to the historical APK member and retains only reports. Run 46208461860 queued at inspection; no success claimed. This is module integrity/provenance, not a vulnerability scan, complete supply-chain proof or device acceptance. No APK built/distributed, native binaries executed from historical archive, signature, permission or platform protection changes; quarantine unchanged. Next inspect actual newest integrated and Syncthing audit outcomes; investigate any hash mismatch without changing trusted pins; finish shared-storage/consent review. Quota unavailable; checkpoint saved.


### Syncthing clean provenance audit and input verification (2026-11-29 KST)
- Actual integrated CI 46207977401/job 141174942915 succeeded; log confirms standard compilation, FileOps, audio, BottomScreenGuestsTest, SystemKeyCaptureTest and SystemKeyCaptureHeldKeysTest targeted tests, optional inference compile and ARM64/license inspection. Individual test counts not confirmed; this supersedes the earlier HTTP 429 blocked accessibility test at a later source revision, not proof of real-device behavior.
- Historical APK build 46200390949/job 141151662019 original logs show Syncthing Android fork f8819078e7dec1e8a954eec839febd9f7385294e, nested Syncthing d6d0181f7d466381c4b39ec8fd944c364f939b32, NDK 30.0.16248370, binary cache hit. Fork TOML at exact commit confirms 2.1.7.0 and Go 1.27.1. Existing build.sh pins these inputs but historical run did not independently compile the cached binary.
- Added read-only .github/workflows/ai-syncthing-provenance.yml (49fe730cea1638e63d375e1a97168174956362d4). Checks out fixed reviewed source and nested revisions, uses fresh build/module caches, records Go/NDK and go.mod/go.sum identities, checks modules and compares clean native build with digest-verified historical APK ZIP/member without running the archived executable. Reports only, no APK generation or binary distribution. Exact byte match is a reproduction check, not a vulnerability audit or proof of runtime safety. Actual results pending; failures must be inspected, not waived.
- Current observed runs: [{"id":46208521872,"sha":"49fe730cea1638e63d375e1a97168174956362d4","status":"in_progress","conclusion":null},{"id":46208461860,"sha":"4e244c5ecc539adb1722a9ed78d6265c80031a42","status":"in_progress","conclusion":null},{"id":46208255676,"sha":"f48b23aa5b1428d89177f3a33025851d0d554274","status":"in_progress","conclusion":null},{"id":46208245170,"sha":"17205fe24bd01f8af18eca5b1098391eaa83035c","status":"in_progress","conclusion":null},{"id":46208216636,"sha":"a36227fb01b684f944e5211f9d7a743ab4dc0041","status":"in_progress","conclusion":null},{"id":46208081426,"sha":"d431a1ebaf1ee2ba908894619744be708b430301","status":"in_progress","conclusion":null},{"id":46208065739,"sha":"1756d7d5095adfaa9419befc482b7324b8af0ca7","status":"completed","conclusion":"success"},{"id":46207977401,"sha":"30879e3aa5f377c47446c9e560ef102095f9332a","status":"completed","conclusion":"success"}]. Do not claim unverified tests passed. Quarantine remains, no signing, detection or platform protection changes. Next inspect outstanding Android CI and Syncthing report, address actual failures, then continue shared storage boundary review and normal provider acceptance. Quota unavailable; checkpoint saved.


### Syncthing mismatch confirmed by two clean rebuilds (2026-11-29 KST)
- Actual runs 46208081426 (job 141175270072), 46208216636 (141175704034), 46208245170 (141175792879) all succeeded; job steps show standard compile, focused tests, optional inference compile and ARM64/license inspection. Individual test counts not confirmed. Latest integrated run 46208255676/job 141175825818 compiled standard source successfully but test dependency resolution failed on Maven Central HTTP 429 for org.robolectric:nativeruntime-dist-compat:1.0.18. No assertion outcome; later steps skipped. Do not change dependency verification or treat this as a pass.
- Read actual logs of both clean Syncthing audits 46208461860/job 141176470692 and 46208521872/job 141176671244: Go module verification/build completed, both independently generated the same SHA-256 337b3098d6d246293a55d8b99028fa557a032c831d3a591869122ac651c6438f (39086944 bytes), differing from digest-verified historical member a7a91ed65dbfa12cb27fec1d376c40d4c6aba1fd4e76d3dca5b54dd172dc00ab (35176688 bytes). Both failed the required equality check. First run additionally encountered cleanup errors on read-only Go module cache, not the cause of the mismatch. Report artifacts 15287829431 and 15288583853 retained. Neither a vulnerability nor a benign explanation is established. No binary or trusted-pin modification, no APK rebuild or distribution, no signing/security policy changes. Preserve quarantine. Next: ordinary retry of transient 429 check when appropriate; independently review historical packaging and provenance evidence without executing suspect artifacts, retain both digests and seek upstream explanation before normal provider/device acceptance. Quota unavailable; checkpoint saved.


### Syncthing packaging evidence and non-executing ELF inspection (2026-11-29 KST)
- Read historical build.yml, app/build.gradle and runtime_inputs.py at 1340f092. Historical job 141151662019 reports Syncthing binary cache hit and successful mergeReleaseNativeLibs, stripReleaseDebugSymbols and packageRelease tasks. Gradle jniLibs packaging does not explicitly exempt Syncthing from stripping. Historical runtime_inputs.py outputs()/required() do not include libsyncthingnative.so, so that manifest verification did not independently bind this library's prepackaging bytes to the APK. The packaging task alone does not establish that it processed this member or explain the observed mismatch. Preserve both original digests and failed equality gates.
- Updated existing .github/workflows/ai-syncthing-provenance.yml in df6cf5a906c47734f1b2bc5dfb7818c58ce96780 (blob 1341432787b2f56f1f5a072f7e8d7296110d9d82) to retain read-only readelf header, section, program-header, dynamic and note reports from both digest-checked historical and clean-build files, using temporary files and bounded tool timeout. No suspect binary execution, binary modification, APK generation or distribution. Exact equality remains mandatory, with no trusted-pin or security policy change. New workflow execution/result not verified yet. Inspect actual reports and seek upstream provenance before ordinary provider acceptance; even a plausible packaging explanation is not a device security verdict.
- Requested one ordinary retry of transient Maven HTTP 429 run 46208255676; GitHub accepted retry. New attempt outcome not yet verified. No dependency changes. Quarantine and normal device acceptance remain. Quota unavailable; checkpoint saved.


### Shared-storage caller review and pending CI (2026-11-29 KST)
- Observed branch HEAD 38286e10eba128c4c4b7521e108edd3ee72080e0 at branch enumeration. Actual runs 46209176544 (Syncthing ELF/provenance, df6cf5a) and 46208255676 attempt 2 (Android source check, f48b23a) in progress; no new success claimed. Prior file operation checks 46208065739, 46208081426, 46208216636 and 46208245170 completed success. Prior Syncthing exact-hash failures unchanged.
- Read StorageRoots.kt, FileOps.kt, FileManagerScreen.kt and storage/copy/link/cancellation tests. File manager explicit delete/bulk-delete confirmation and conflict choices exist; typed rename/create protections present. StorageRoots canonical containment falls back to absolute path if canonicalization fails, and emulated-root classification is a raw prefix comparison. These are root discovery/labeling concerns, not proof of a platform permission bypass. FileManagerScreen root is navigation state, not a security boundary; generic FileOps deliberately supports writes through destination links (existing FileOpsCopyTest contract), so AI/file-picker paths must not assume it confines operations to a selected root. Do not globally change generic link behavior without caller-specific tests; preserve established committed-move cancellation semantics (FileOpsCancellationTest). Proposed next step: fail closed on unavailable canonical paths in discovery, exact path-segment classification, targeted regression cases; review AI callers separately for explicit file selection and no-follow/write boundaries.
- Source review only in this checkpoint; no source edits or new CI triggered while outstanding checks run. No APK, trust-pin, signing, permissions or device-protection changes. Keep quarantine and ordinary acceptance process. Quota unavailable; handover saved.


### Storage-root containment staging (2026-11-29 KST)
- Actual Syncthing ELF audit 46209176544/job 141178754816 completed failure at required equality comparison; original log confirms third clean rebuild SHA-256 337b3098d6d246293a55d8b99028fa557a032c831d3a591869122ac651c6438f (39086944 bytes), historical a7a91ed65dbfa12cb27fec1d376c40d4c6aba1fd4e76d3dca5b54dd172dc00ab (35176688 bytes). Go build/module step passed; ELF report artifact 15288907735 uploaded; report contents not independently inspected yet. Quarantine and required equality retained.
- Android source check 46208255676 attempt 2 still in progress at inspection. To avoid starting overlapping source CI, staged code in ai-storage-root-boundary-next from 997164d2c9d4c815d2ad598937b1039bbc206356, commit 8adaa3713aedbc5c08daf0ca5f393bf31fe0e7e3: StorageRoots canonical containment now rejects IOException/SecurityException rather than using lexical fallback, emulated classification requires a full path segment; three regression methods cover sibling paths, failed canonicalization, symlink alias outside volume and emulated-prefix lookalikes. Existing source CI workflow adds both StorageRoots test classes and filters. Source-only staging, not compiled or tested yet, does not confine generic file operations or solve concurrent filesystem changes. No APK, permission, signing or platform protection changes. Next inspect retry outcome, integrate staging code into verification branch with ancestry check and run focused CI; independently inspect preserved ELF reports and investigate provenance. Quota unavailable; handover saved.


### ELF report inspection and additional section-digest evidence (2026-11-29 KST)
- Downloaded actual report artifact 15288907735, ZIP CRC check passed. comparison.json confirms the historical/rebuilt hashes and sizes from the previous checkpoint. Compared complete historical-elf.txt and rebuilt-elf.txt: same AArch64 ELF64 DYN type, entry point, program headers, dynamic section and note output; differences in section header table offset/count/index, and presence of .symtab/.strtab in rebuilt only with changed .shstrtab. Historical ELF has 30 section headers, clean build 32. This is consistent with routine packaging symbol stripping, but metadata similarity does not prove equal section bytes, exact packaging provenance, lack of malicious code or device acceptance. No binary modification or execution performed.
- Staged extra read-only allocated ELF section digest reporting in ai-storage-root-boundary-next commit a65932dd0ac069fa7c95736b89d0e79706a02c84. Validates ELF64/AArch64 section-table bounds and section names, compares allocated-section data hashes and metadata, reports NOBITS metadata without reading nonexistent file data. Original full-file equality gate retained and no APK or binary emitted. Workflow not run or tested yet; this is supplementary diagnostic evidence, not a security verdict.
- Actual Android retry 46208255676 attempt 2/job 141178776889 still compiling standard source at inspection; original verification branch HEAD 997164d2, storage staging was two commits ahead and zero behind before this change. Do not integrate while existing check active. Next verify retry outcome, compare branch ancestry, integrate focused tests with non-force ref update, then obtain new provenance diagnostics or upstream verified packaging evidence. Keep quarantined APK on hold. No changes to signatures, permissions, system protection or trusted digests. Quota unavailable; checkpoint saved.


### Integrated storage checks and ELF diagnostic verification (2026-11-29 KST)
- Actually opened artifact 15288907735 in local container: ZIP CRC passed, unified readelf diff confirms the previously documented section table/symbol table differences only in reported structure. No binary equivalence conclusion. Copied the staged allocated_sections parser into local Python harness using non-executable in-memory fixtures: six assertions/checks passed (known data SHA-256, NOBITS handling, changed data detection, rejected truncated header, truncated table and out-of-bounds section). This is a local parser smoke test only, not a real binary or complete workflow test.
- Actual Android source check 46208255676 attempt 2/job 141178776889 completed success; all compile, targeted file/audio/input tests, optional inference compile and ARM64/license steps succeeded. No individual test counts verified. No device acceptance.
- Confirmed original branch HEAD 997164d2 and staging HEAD 1d09d6607af60cc72d421c8779b81bc6d0e14c66, ahead 4 behind 0, then fast-forwarded ai-independent-apk-verification-next with expected SHA and force=false. Verified remote HEAD. New runs 46209758951 (Syncthing read-only allocated section evidence) and 46209759108 (Android source check including StorageRoots tests) actually in progress at inspection, both pinned to 1d09d6607af60cc72d421c8779b81bc6d0e14c66. No passing result yet. No APK generated or distributed; full-file equality gate, quarantine, permissions, signing and platform protection remain unchanged. Next inspect both run results and section reports, fix actual errors, continue independent review. Quota unavailable; checkpoint saved.


### Bounded backup history staging (2026-11-29 KST)
- Integrated CI runs 46209758951 (Syncthing) and 46209759108 (Android source) were still in progress at inspection, in Go rebuild and Kotlin compile respectively; neither result is yet available. Existing quarantine and required full-file comparison remain unchanged.
- Reviewed GameAgent, GamePatchStore and FolderUsage. Selected a bounded backup history improvement: existing backup directory enumeration accumulated every matching path and potentially read every candidate. Staged commit 9a3a52d8fc517e1aa7ee840d5920fadf88a5d6e6 on ai-backup-history-budget-next from b41a2a33cd30115abc9f0dfa446c26d09f3f8cc8. History now counts all directory entries (2048 maximum) and checks at most 128 sorted candidates per call, returning explicit incomplete-search Korean status rather than pretending no backup exists. No backup removal or write behavior changed. These limits are chosen conservative staging defaults, not benchmark-derived or hard wall-clock limits; older backups may be outside the read budget. Existing cancellation and per-file byte caps retained. Added two tests preserving backup and target contents under both limits, included GamePatchTest in Android source workflow. New code has not been compiled or tested yet. No new APK, signing, permission or platform protection changes. Next check active CI, review actual results, then ancestry-check and integrate staged change. Quota unavailable; checkpoint saved.


### Allocated ELF section evidence confirmed (2026-11-29 KST)
- Actual run 46209758951/job 141180594474 completed failure at retained whole-file equality gate, after successful source verification and clean Go rebuild. Log shows `Allocated-section differences: []`. Downloaded actual report artifact 15289591377 (ZIP SHA-256 6ab85e4055b2ac368b93ff3d91b6ccbf0d90aa5c7ddb74fe93069854d25a4a0d, CRC all OK). Parsed allocated-sections.json: 27 allocated sections per ELF, 24 file-backed section hashes and metadata match; 3 NOBITS sections (.relro_padding, .bss, .noptrbss) match in metadata, not file hashes. Full readelf diff shows only section-table location/count/name index and rebuilt .symtab/.strtab/.shstrtab differences. This supports ordinary symbol stripping as explanation but does not prove exact packaging provenance or whole-file identity, or device safety. No modifications to either binary, no execution, no gate relaxation. Keep APK quarantine. Android source check 46209759108/job 141180594886 remains compiling; no new test success claimed. Staging branch ahead 2 behind 0 at inspection before this note. Next inspect Android result, then integrate bounded backup staging only after confirmed success and ancestry checks; retain independent evidence and seek upstream verified packaging provenance. No APK built or distributed. Quota unavailable; checkpoint saved.


### Backup history host verification and integration (2026-11-29 KST)
- Local container independently rechecked actual report 15289591377: CRC OK, ZIP digest 6ab85e4055b2ac368b93ff3d91b6ccbf0d90aa5c7ddb74fe93069854d25a4a0d, 27 allocated sections each, 24 file-backed hashes, empty differences. Full-file mismatch and quarantine remain.
- Reconstructed exact staged GamePatchStore.kt locally and verified git hash-object matches fetched blob 277bfba6b828a8e35c4110941bbe356bee9a5d58. Compiled with kotlinc and ran independent JVM harness: 4/4 scenarios passed (normal history/restore, inclusive directory limit and overflow, inclusive candidate limit and overflow, cancellation propagation). Fixtures only in temporary local directories; checked original backup byte preservation and game file content. Not Android/Gradle full suite or real device test. UI source review confirms history.status displayed on opening dialog; restore result message may supersede status. No new source edits in this step.
- Actual integrated source check 46209759108/job 141180594886 completed success, all reported steps passed including targeted StorageRoots tests and optional inference compile. No individual test counts confirmed. Fast-forwarded verification branch from b41a2a33cd30115abc9f0dfa446c26d09f3f8cc8 to 771cf458d30bc6d678021285a66cd9bb5dbd4a38, ahead 3 behind 0, force=false, remote head verified. Current runs observed: [{"id":46210290199,"name":"Independent AI Android source check","sha":"771cf458d30bc6d678021285a66cd9bb5dbd4a38","status":"in_progress","conclusion":null},{"id":46210290170,"name":"AI game file tests","sha":"771cf458d30bc6d678021285a66cd9bb5dbd4a38","status":"in_progress","conclusion":null},{"id":46209758951,"name":"AI Syncthing clean provenance audit","sha":"1d09d6607af60cc72d421c8779b81bc6d0e14c66","status":"completed","conclusion":"failure"},{"id":46209759108,"name":"Independent AI Android source check","sha":"1d09d6607af60cc72d421c8779b81bc6d0e14c66","status":"completed","conclusion":"success"},{"id":46209176544,"name":"AI Syncthing clean provenance audit","sha":"df6cf5a906c47734f1b2bc5dfb7818c58ce96780","status":"completed","conclusion":"failure"}]. New backup Android CI not counted as passed; check new run before further integration. No APK or security setting changes. Quota unavailable; checkpoint saved.


### Backup CI result and packaging evidence gap (2026-11-29 KST)
- Actual JVM game file CI 46210290170/job 141182251776 completed success; raw JUnit 4.13.2 log states `OK (142 tests)`. Android source CI 46210290199 observed job state: [{"id":141182251765,"status":"in_progress","conclusion":null,"steps":[{"name":"Set up job","status":"completed","conclusion":"success"},{"name":"Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"completed","conclusion":"success"},{"name":"Restore reviewed pack inputs for Gradle configuration","status":"completed","conclusion":"success"},{"name":"Compile standard AI screens and OCR integration","status":"in_progress","conclusion":null},{"name":"Run focused file and audio operation regression tests","status":"pending","conclusion":null},{"name":"Compile the opt-in local inference adapter","status":"pending","conclusion":null},{"name":"Inspect inference SDK ARM64 libraries and published license metadata","status":"pending","conclusion":null},{"name":"Post Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"pending","conclusion":null}]}]. Do not claim pending tests passed.
- Reviewed historical source at 1340f0920e0c7bc5178fec0186390e01bf2e113d: root build.gradle pins Android Gradle Plugin 8.8.0; app/build.gradle declares default NDK 27.3.13750724 with project-property override; historical CI invokes assembleRelease with NDK_VERSION 30.0.16248370. Original build job 141151662019 log confirms Syncthing cache restored, :app:mergeReleaseNativeLibs, :app:stripReleaseDebugSymbols and :app:packageRelease executed. This is task-level evidence only; no retained per-file strip input/output hash was found. runtime_inputs.py outputs list covers selected native and runtime assets but not libsyncthingnative.so. Historical source record and cached binary provenance therefore remain incomplete even though the allocated ELF sections match. For a future authorized clean build, retain source revision, verified dependencies, toolchain versions, pre-packaging and packaged component hashes and build provenance as independently reviewed evidence; do not alter historical bytes or waive equality gates. No source, APK, signatures or device protection changes in this checkpoint. Quarantine remains. Next verify Android CI completion, then continue release provenance review and normal authorized security evaluation. Quota unavailable; checkpoint saved.


### Folder analysis budget staging (2026-11-29 KST)
- Actual game file CI 46210290170/job 141182251776 succeeded; raw JUnit log `OK (142 tests)` confirms both new backup history regression tests included at integrated source 771cf458d30bc6d678021285a66cd9bb5dbd4a38. Android check 46210290199/job 141182251765 still compiling at inspection, not passed yet.
- Staged FolderUsage.kt and GamePatchTest.kt improvements on ai-folder-analysis-budget-next, commit fa9390b5a57d463fff47335871b5e4cbf36c3ceb, based on 145ba8047e4b5f584ab61c0ab9287b4ff8519121. Folder analysis now enforces existing documented maximum of 10,000 entries (rejects caller limits outside 1..10000), checks cancellation before traversal, on directory exit and before returning report. Added two regression methods covering invalid/exact limits, partial result and final cancellation on empty directory; source CI path filters include FolderUsage/GamePatchTest. No file deletion or permission changes. New staging not yet compiled or tested. This is a count bound and cooperative cancellation, not a hard wall-clock limit or full filesystem race protection. Next inspect Android result, integrate staged changes only after CI success and ancestry check; keep APK quarantine and independent provenance requirement. No APK generated or distributed. Quota unavailable; checkpoint saved.


### Folder analysis local JVM verification and branch divergence (2026-11-29 KST)
- Reconstructed fetched FolderUsage.kt locally, verified git hash-object exactly bde7d417e2f171864e21abce81573ae33f7cfeb3, compiled with installed kotlinc and ran a temporary JVM harness. Four scenarios passed: final cancellation (including expected 4 callbacks on empty folder), invalid budgets, exact/partial budgets and unchanged fixture, symlink exclusion and duplicate candidate accounting. Local smoke tests only, not Gradle/full suite or actual Android. Temporary fixture only.
- Actual Android source check 46210290199/job 141182251765: standard Kotlin/OCR compile completed success; targeted tests in progress, optional adapter compile and ARM64/license checks pending. Do not claim full pass.
- Verification branch advanced independently to 85556267d0e45e16c2112801e6bad47f980e94d4; staging head c0e9e595083f398f02a78814f24034d18b105be3 at inspection. Comparison ahead 2/behind 1. Inspected intervening commit: only handover documentation changed, including historical packaging evidence gap. Preserve both notes; after active CI succeeds use a non-force merge or replay reviewed code on current verification head with expected SHA, never discard the independent checkpoint. No new APK, permission, signing, detection or device protection changes. Existing quarantine and whole-file equality gate remain. Quota unavailable; checkpoint saved.


### Android test infrastructure failure and diagnostic retention (2026-11-29 KST)
- Actual Android check 46210290199 attempt 1/job 141182251765 completed failure. Standard Kotlin/OCR compile succeeded. Raw log shows 60 tests completed, 5 reported failures (FileOpsCancellationTest, FileOpsCopyTest, FileOpsLinksTest, BottomScreenGuestsTest, SystemKeyCaptureHeldKeysTest classMethod); each stack points to Robolectric MavenArtifactFetcher.java:129, ExecutionException and IOException in HttpURLConnection. Exact HTTP status and artifact not shown; do not assume 429 or claim all five were application assertions. Optional inference compile and ARM64/license checks skipped. JVM CI 46210290170 remains 142/142 pass, separate from this Android check. Requested ordinary failed-job retry via GitHub and received success=true; retry result not yet verified.
- On staging branch ai-folder-analysis-budget-next, commit 55411694fb52514ed5b3d33f9d1c9e2b6d84a290 adds Gradle --stacktrace and always-run upload of focused TEST-*.xml reports only, pinned upload action already used elsewhere, seven-day retention. No dependency version, permissions, tests, failure gates or security policy changes. Not run yet. This should help distinguish infrastructure from assertions; do not treat upload as a test pass. Verification branch 85556267d0e45e16c2112801e6bad47f980e94d4 and staging have diverged due to an independent handover-only commit; preserve both histories after retry success. No APK built or released. Syncthing whole-file comparison remains unresolved and historical APK quarantined. Quota unavailable; checkpoint saved.


### Reconciled staging history (2026-11-29 KST)
- Android source check 46210290199 attempt 2/job 141183681132 is in progress, compiling standard Kotlin/OCR at inspection; no new pass claimed. Both branches appended independently to handover after common ancestor 145ba8047e4b5f584ab61c0ab9287b4ff8519121. Verified the verification-side change 85556267d0e45e16c2112801e6bad47f980e94d4 modifies this document only. Reconciled both complete append sequences in staging using a two-parent commit; no runtime source or CI policy changes beyond previously staged changes. No force push; active verification branch remains unchanged until retry passes. Next check run outcome and ancestry, then fast-forward if appropriate. Historical APK remains quarantined; no signature, permission, protection or gate changes. Quota unavailable; checkpoint saved.


### Future Syncthing packaging evidence collector (2026-11-29 KST)
- Reviewed current build.yml Syncthing cache/build steps, assembleRelease and runtime_inputs.py, existing apk_inventory.py and source comparison workflow. Historical prepackaging bytes were not retained by the existing runtime manifest, so historical provenance remains unresolved. New standalone read-only evidence collector tools/ci/syncthing_packaging_evidence.py and four synthetic unit-test methods saved in staging commit e7ce72f173f73b330902e7f610416f290327b198. Records prepackaging component SHA-256/size and separately packaged fixed ARM64 member SHA-256/size, rejects empty/oversized/missing/duplicate input, binds reports to supplied full source revision and explicitly does not assert independent provenance or device acceptance. A supplied revision and reported hashes alone are not authenticated provenance. Script not wired into release workflow, not compiled/tested yet, no APK generated. It is supplementary evidence only, not an alternate release gate. Existing equality gate and quarantine remain unchanged.
- Android retry latest observed state: [{"id":141183681132,"status":"in_progress","conclusion":null,"steps":[{"name":"Set up job","status":"completed","conclusion":"success"},{"name":"Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"completed","conclusion":"success"},{"name":"Restore reviewed pack inputs for Gradle configuration","status":"completed","conclusion":"success"},{"name":"Compile standard AI screens and OCR integration","status":"in_progress","conclusion":null},{"name":"Run focused file and audio operation regression tests","status":"pending","conclusion":null},{"name":"Compile the opt-in local inference adapter","status":"pending","conclusion":null},{"name":"Inspect inference SDK ARM64 libraries and published license metadata","status":"pending","conclusion":null},{"name":"Post Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"pending","conclusion":null}]}]. Main verification branch left unchanged; staged changes include prior reconciled notes. Next test standalone collector with synthetic fixtures, inspect retry completion, then integrate reviewed changes if appropriate. No signing, permissions or protection changes. Quota unavailable; checkpoint saved.


### Packaging evidence unit tests (2026-11-29 KST)
- Reconstructed both staged Python files in a temporary local directory; git hash-object exactly matched fetched blobs 2ea03314ff1dde50248ece2716b746355b17c78c (collector) and c24ac8155043b63a06045e970461a2cfc5e93bd2 (tests). Executed `python3 -m unittest -v test_syncthing_packaging_evidence`: Ran 4 tests, OK. Synthetic fixtures only; no real APK analyzed, no binary modification, no independent provenance or device acceptance. Collector not yet wired into release workflow.
- Android retry observed state: [{"id":141183681132,"status":"in_progress","conclusion":null,"steps":[{"name":"Set up job","status":"completed","conclusion":"success"},{"name":"Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"completed","conclusion":"success"},{"name":"Restore reviewed pack inputs for Gradle configuration","status":"completed","conclusion":"success"},{"name":"Compile standard AI screens and OCR integration","status":"completed","conclusion":"success"},{"name":"Run focused file and audio operation regression tests","status":"in_progress","conclusion":null},{"name":"Compile the opt-in local inference adapter","status":"pending","conclusion":null},{"name":"Inspect inference SDK ARM64 libraries and published license metadata","status":"pending","conclusion":null},{"name":"Post Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"pending","conclusion":null}]}]. Existing verification branch 85556267d0e45e16c2112801e6bad47f980e94d4 unchanged; staging before this checkpoint 0acd9e3e04efe33e338be127830f01a63c81f85e ahead 8 behind 0. Continue to wait for retry result before integrating. Existing whole-file equality gate and historical APK quarantine remain unchanged. No APK generated, signing, permissions or platform protection changes. Quota unavailable; checkpoint saved.


### Second Android retry failure and diagnostic source CI (2026-11-29 KST)
- Actual 46210290199 attempt 2/job 141183681132 completed failure: standard compile success, 60 tests completed/5 reported failures, same five classMethod MavenArtifactFetcher.java:129 / ExecutionException / HttpURLConnection IOException locations; optional compile and ARM64/license steps skipped. Current exact URL/HTTP status still absent. Rechecked older 46208255676 attempt 1/job 141175825818 raw log: Gradle download of org.robolectric:nativeruntime-dist-compat:1.0.18 from canonical Maven Central returned HTTP 429. That older event is not proof of current resolver response. No blind retry or test exclusions.
- Inspected Robolectric upstream 4.16.1 Logger.java and MavenDependencyResolver.java: actual logger switch is robolectric.logging.enabled=true, resolver normally uses ~/.m2/repository. Existing Gradle config already points to canonical Maven Central; no need for untrusted mirror. Staged a narrowly gated Gradle test logging property, full failure exception formatting, enabled it in focused source CI, retained XML diagnostics, and allowed this source-only workflow on ai-folder-analysis-budget-next so it can be validated without integrating failed prior state. Added Python packaging fixture test to same CI. All existing test selectors, dependency versions, checksum requirements and release policy unchanged; no offline bypass. No APK build/packaging invoked. Actual staging CI status must be checked after this commit. Main verification HEAD 85556267d0e45e16c2112801e6bad47f980e94d4 unchanged. Quota unavailable; checkpoint saved.


### Successful source staging validation and integration (2026-11-29 KST)
- Actual staging run 46216073708/job 141200393543 at c87c755e77cee3a54c5403fe8d160a68a2f302e3 completed success, all steps passed including Python packaging fixtures (log Ran 4 tests), standard Kotlin/OCR compile, focused regression tests, XML upload artifact 15291922765, opt-in local inference compile and ARM64/license inspection. Individual Android test counts not verified. This successful run does not prove the cause of the two earlier download failures or permanent network resolution; no dependency/test exclusions. No device acceptance.
- Verified source staging was 10 commits ahead/0 behind 85556267d0e45e16c2112801e6bad47f980e94d4, exact run SHA matched staging. Fast-forwarded verification branch with force=false and expected SHA; confirmed remote HEAD c87c755e77cee3a54c5403fe8d160a68a2f302e3. New actual runs on that SHA in progress: 46217110099 Gradle runtime audit, 46217110040 Android source check, 46217110034 game file tests, 46217110038 release tool tests. Do not claim outcomes yet. No APK generated by this integration; historical APK remains quarantined, Syncthing exact file equality unresolved, independent provenance and ordinary device acceptance required. Packaging evidence collector remains standalone, not wired into actual release build. No signature, permission, protection or gate changes. Quota unavailable; checkpoint saved.


### Integrated runtime and regression evidence (2026-11-29 KST)
- Verified actual integrated game file CI 46217110034/job 141203603757 raw JUnit `OK (144 tests)`, release tools CI 46217110038/job 141203603877 six Python groups 6+3+6+3+13+12=43 tests, all OK. Gradle runtime audit 46217110099/job 141203603955 succeeded, artifact 15292226444. Downloaded and opened actual ZIP locally, CRC valid; archive SHA-256 4aa4553310f81489fa98b477f8b41ce09e3854259169bfab469ceefa0a6b0965; releaseRuntimeClasspath report sourceCommit c87c755e77cee3a54c5403fe8d160a68a2f302e3, trackedTreeClean=true, Gradle 8.10.2, OCR=true/local AI=false, 166 components, 792 dependency entries, 144 hashed external artifacts. Dependency resolution/inventory only, not a vulnerability scan or APK safety attestation.
- Downloaded actual successful staging Android XML artifact 15291922765 (run 46216073708/job 141200393543); ZIP CRC valid; parsed 10 test suites, totals 103 tests, 0 failures/errors/skips, including 39 GamePatchTest, 8 StorageRootsTest, 2 StorageRootsVolumeTest. These counts refer to staging run on exact integrated source SHA, not newly triggered run. The test counts across suites overlap, do not sum as unique tests.
- Latest integrated Android run 46217110040 observed state: [{"id":141203603989,"status":"in_progress","conclusion":null,"steps":[{"name":"Set up job","status":"completed","conclusion":"success"},{"name":"Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"completed","conclusion":"success"},{"name":"Test read-only packaging evidence with fixtures","status":"completed","conclusion":"success"},{"name":"Restore reviewed pack inputs for Gradle configuration","status":"completed","conclusion":"success"},{"name":"Compile standard AI screens and OCR integration","status":"in_progress","conclusion":null},{"name":"Run focused file and audio operation regression tests","status":"pending","conclusion":null},{"name":"Preserve focused regression XML diagnostics","status":"pending","conclusion":null},{"name":"Compile the opt-in local inference adapter","status":"pending","conclusion":null},{"name":"Inspect inference SDK ARM64 libraries and published license metadata","status":"pending","conclusion":null},{"name":"Post Run actions/checkout@11bd71901bbe5b1630ceea73d27597364c9af683","status":"pending","conclusion":null}]}]. No new source modifications or APK build in this checkpoint. Independent Syncthing whole-file equality unresolved, historical APK quarantine remains. Next verify integrated Android results, preserve actual XML counts, prepare evidence plan for an independently reviewed future build. Existing signatures, permissions, protections and release gates unchanged. Quota unavailable; checkpoint saved.


### Future build packaging evidence integration staging (2026-11-29 KST)
- Latest actual integrated Android source run 46217110040/job 141203603989: standard Kotlin/OCR compile and packaging fixtures succeeded; targeted regression tests in progress at initial inspection. No integrated pass claimed.
- Reviewed build.yml triggers (this new branch is not an APK push-build target), existing Syncthing source/cache/build steps, assembleRelease, runtime checks and inventory upload. Prepared separate ai-packaging-evidence-integration-next branch from verification HEAD 09ff5b15648e4a46399594beab09815de04cf756. Added independent AI-branch-only prepackaging fixture tests and source component snapshot before Build; record exact build commit/tree, Syncthing source/fork, cache-hit status, NDK and script/version-file hashes. After normal build, read packaged component report and APK hash; preserve report-only diagnostics even on failure. Existing build/test/signature/permission gates and cache behavior unchanged. Collector reports are supplementary and do not assert independent provenance or device acceptance. Historical APK remains quarantined; full-file equality unresolved. No APK workflow dispatched, no binary generated or distributed. Workflow edits not executed or validated by a full build; next inspect integrated CI and review staged workflow before any authorized future clean build. Quota unavailable; checkpoint saved.


### Integrated Android verification completed (2026-11-29 KST)
- Actual integrated run 46217110040/job 141203603989 completed success on c87c755e77cee3a54c5403fe8d160a68a2f302e3; all reported steps passed. Downloaded artifact 15292905403 to local container, verified ZIP CRC (no bad member), SHA-256 1b0ae0375d98a83b5f9a3cd47271a45132d0383afdce9d48113f3cea667b7644; parsed 10 XML suites: 103 tests, 0 failures, 0 errors, 0 skipped (39 GamePatchTest, 19 FileOpsCopyTest, 7 FileOpsCancellationTest, 8 FileOpsLinksTest, 8 StorageRootsTest, 2 StorageRootsVolumeTest, 5 BoundedProcessOutputTest, 7 BottomScreenGuestsTest, 5 SystemKeyCaptureHeldKeysTest, 3 SystemKeyCaptureTest). Raw log confirms 4 Python fixture tests and AArch64 inference JNI library plus Apache 2.0 POM license metadata. This is source-level validation, not device acceptance or complete security audit.
- Reviewed staged build.yml at a769c505bc4e8bc1344c53c1485d4466de1104fa, blob fba4811faf01409fb63883b0a4de73ef0cfd39c1: evidence capture surrounds normal build, report-only artifact and no gate relaxation. Workflow edits remain unexecuted; historical APK provenance and quarantine unchanged. Verification branch HEAD at inspection 09ff5b15648e4a46399594beab09815de04cf756. No build dispatched, no APK distributed. Next validate workflow syntax and fixture coverage before integration; quota unavailable, checkpoint saved.


### Additive packaging workflow static check (2026-11-29 KST)
- Read exact build.yml blobs 414c506f38b1889e0e1f1de8b3fe7109b4ddeed2 (base) and fba4811faf01409fb63883b0a4de73ef0cfd39c1 (staged). Removing precisely the two inserted evidence blocks yields byte-for-byte base workflow; no original build, test, sign or permission policy edits. Verified ancestry ahead 2/behind 0 before this checkpoint.
- Added regression check to existing tools/tests/test_ci_checks.py for YAML parsed step order, AI branch conditions, source binding, report-only path, pinned artifact action, bash -n and unchanged failure behavior; enabled existing host-only release tool CI on evidence staging branch. This runs source checks only; new test not yet executed at checkpoint. No APK build trigger added or dispatch requested. Historical APK remains quarantined; independent provenance unresolved. Next inspect host CI then integrate if appropriate. Quota unavailable; checkpoint saved.


### Workflow test syntax correction (2026-11-29 KST)
- Actual host run 46217695063/job 141205393840 failed importing test_ci_checks.py at line 272, SyntaxError unterminated string literal. Earlier five test groups 6+3+6+3+13=31 passed. Root cause: JavaScript string replacement interpreted regex end-anchor followed by quote as replacement special sequence, duplicating original suffix into new method. Corrected in commit 71daf00950fe101d680c85bd288804c6710a3249 using direct slicing and Python regex end-of-string anchor \\Z. Verified removing only newly inserted method yields original test_ci_checks.py byte-for-byte. All original test assertions retained; no build workflow edits or release gate relaxation. New run state at inspection: [{"id":46217765054,"sha":"71daf00950fe101d680c85bd288804c6710a3249","status":"in_progress","conclusion":null},{"id":46217695063,"sha":"1ff56a1c15e0dd00ddb142ab54d92eda57a2f9fd","status":"completed","conclusion":"failure"}]. Do not claim successful test until verified. No APK build or distribution. Historical quarantine remains. Quota unavailable; checkpoint saved.


### Packaging evidence workflow validation and integration (2026-11-29 KST)
- Actual host-only release tool run 46217765054/job 141205610235 completed success; raw log six groups 6+3+6+3+13+13=44 tests all OK, including added YAML workflow order, branch scope, report path, shell syntax and upload checks. Compared tested commit 71daf00950fe101d680c85bd288804c6710a3249 to staging c59734d546e3d13114569d64c952dfdaf02c3cb5: one additional handover-only commit. Confirmed staging ahead 5/behind 0 relative to 09ff5b15648e4a46399594beab09815de04cf756. Fast-forwarded verification branch with force=false and expected SHA; remote HEAD confirmed c59734d546e3d13114569d64c952dfdaf02c3cb5. Latest verification branch runs: [{"id":46217842428,"name":"AI release tool tests","sha":"c59734d546e3d13114569d64c952dfdaf02c3cb5","status":"in_progress","conclusion":null},{"id":46217110034,"name":"AI game file tests","sha":"c87c755e77cee3a54c5403fe8d160a68a2f302e3","status":"completed","conclusion":"success"},{"id":46217110038,"name":"AI release tool tests","sha":"c87c755e77cee3a54c5403fe8d160a68a2f302e3","status":"completed","conclusion":"success"},{"id":46217110099,"name":"AI Gradle runtime audit","sha":"c87c755e77cee3a54c5403fe8d160a68a2f302e3","status":"completed","conclusion":"success"},{"id":46217110040,"name":"Independent AI Android source check","sha":"c87c755e77cee3a54c5403fe8d160a68a2f302e3","status":"completed","conclusion":"success"},{"id":46210290170,"name":"AI game file tests","sha":"771cf458d30bc6d678021285a66cd9bb5dbd4a38","status":"completed","conclusion":"success"}]. No APK build or dispatch, no release gate, signing or device protection change. Full build integration remains untested; historical APK quarantine and exact-byte independent provenance requirement remain. Next verify host CI on integrated source, review independent clean-build provenance prerequisites. Quota unavailable; checkpoint saved.


### Integrated release checks and current native source pin review (2026-11-29 KST)
- Actual integrated release-tool run 46217842428/job 141205845278 completed success. Raw log groups 6+3+6+3+13+13=44, all OK; the staged workflow tests therefore passed again after integration. Earlier Android 103/103 and game-file 144/144 are source-level evidence on earlier code-identical runtime source, not full APK/device validation.
- Compared complete, non-truncated Git trees for historical reviewed source 1340f0920e0c7bc5178fec0186390e01bf2e113d and current verification HEAD 26db528113a6d67ba7e30248a2e2b4ae3e7e54a9. Syncthing build script blob remains ca9338eb622ace561bda38c1822f9aee0506e7f8 and outer submodule gitlink remains f8819078e7dec1e8a954eec839febd9f7385294e at both revisions. Gradle and workflow blobs differ. Source pin agreement is not historical binary provenance or proof of the security warning cause. Existing historical exact-byte gate remains failed. Read readiness tests and native provenance review; no automatic verification-branch APK build trigger and official publication remains main-only. Next prerequisites: independent review of unresolved historical packaging evidence; for any future reviewed clean build, verify exact source/submodule/toolchain/dependency inputs, retain prepackaging and packaged hashes, run required complete suite and ordinary signed-package review without weakening gates. Keep rejected historical APK quarantined and do not distribute or bypass device protections. No APK build dispatched and no source/security setting changed in this checkpoint. Quota unavailable; checkpoint saved.


### Legacy log migration data preservation staging (2026-11-29 KST)
- Latest integrated CI statuses rechecked: release tools 46217842428, game files 46217110034, Gradle inventory 46217110099 and Android source 46217110040 successful. Historical Syncthing audit remains failed and APK quarantine unchanged.
- Independent source review of LogMigration.kt found recursive copy treated null directory enumeration as success, could merge/overwrite existing tools directory, and attempted source deletion after copy; original source and destination checks followed final symlinks. LinuxRuntime legacyLogDir is separate Downloads/DroidDeckAI. Staged conservative data-preservation change on ai-legacy-log-integrity-next: no recursive copy/delete fallback or merge; only non-replacing Files.move for a regular entry or directory when file stores agree and final source/destination parent checks pass. Unmoved/conflicting/cross-filesystem logs stay in legacy location, recorded as retained in one-time marker; cross-volume migration is no longer automatic, and no new import UI. Marker created without replacement. Four focused JVM test methods added and source-only CI enabled on staging. No APK build; no install-warning workaround, signing, permission, native binary or platform-security setting changes. Limitations: ancestor aliases, concurrent path replacement and device file-store support are not proven; tests only cover ordinary controlled fixtures. Actual source CI not yet verified. Quota unavailable; checkpoint saved.
