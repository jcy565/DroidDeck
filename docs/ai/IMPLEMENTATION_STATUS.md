# DroidDeck AI V3 검증 기록

2026-12-18 KST · Preview · 기준 브랜치 `ai-quality-apk-check` · 인계서 HEAD `f3ac274207c15b59a8d81222f666e21931f0cb94`

## 변경 이력

|작업|커밋|구현 경로와 검증 범위|
|---|---|---|
|P0.1–2|[58362b2](https://github.com/jcy565/DroidDeck/commit/58362b2ff7d2b8ecdb938fc741ac790fb3fd1ba8)|app/build.gradle, tools/offline-ai/{version-code,ai-build-signer.txt,bundle.py,sign-termux.sh}, build.yml. 인증서 핀, 버전 예약, 빌드 정보, 서명 도구|
|P1–2|9b9e6ee63269ef11dd8f4796fc15cd0bb94b018e|files/{GameAiPanel,ConversationStore,GameAgent,OfflineAi,GamePatchStore}, ui/{LibraryPage,GameDetail}, unit-tests.yml. 대화, 도구 선택, 수동 승인|
|P0.4, P3–4|ccc91dd5e3523a6f9479590d0b6e141c00b9ee58|update/{AiRelease,AppUpdates,SelfInstaller}, files/{LanguageTable,KoreanPatchDialog,FolderUsage,HighQualityAiModel,AiModelPanel,AiModelCatalog}, 로컬 서명 도구|
|P0–5|05679eae05e53b26f7b2b1917df1eecc1bf9e74d|RuntimeReview, GameAgent, GameAiPanel, OfflineAi, GameDetail, UpdatesMenu, UpdatesPage, UpdateWatch, SignCatalog.java, prepare-catalog.sh, publish-preview.sh, chat_smoke.py 및 테스트|
|P0.3|5719f3ebf248bba13ab91c8d81ef0ea4f46bc28e, 0bbb9642c3d1afad530cd7428a5a92dd8205409d|[예약 작업 변경안](https://github.com/jcy565/DroidDeck/compare/main...ai-v3-scheduled-sync)과 독립 Git fixture. 당시 main 미반영|
|P0.3|[048a091](https://github.com/jcy565/DroidDeck/commit/048a091ac17552a41d9e431a8350e8ef63033e98)|승인된 main 변경. .github/workflows 아래 ai-upstream-watch.yml, ai-model-smoke.yml, ai-native-check.yml, unit-tests.yml 네 파일만 변경. 기존 main 배포 방지를 위해 이 커밋에만 [skip ci] 사용|
|P0–5|[6201a09](https://github.com/jcy565/DroidDeck/commit/6201a0919fb123273a078615daeaa6e93c82503a)|files/{GameAgent,AgentJournal,GameAiPanel,ArchiveEvidence,ModLayers,ModStudio,ModStudioDialog,OfflineAi}, offline_ai.cpp, AgentExtensionsTest, tools/offline-ai/{version-code,bundle.py,chat_smoke.py,sign-termux.sh,update-termux.sh}|

Kotlin 경로는 app/src/main/java/com/droiddeck/launcher 아래, 테스트는 app/src/test/java/com/droiddeck/launcher 아래에 있다.

## 요구사항별 범위

|항목|상태|증거와 남은 검증|
|---|---|---|
|4.1 패키지, 버전, 데이터|CODED|AI suffix와 기존 저장 경로 유지. 버전 26 예약. 설정·DB 마이그레이션 없음. 실제 v22 덮어쓰기와 데이터 비교 필요|
|4.2 개인 서명|CODED|기존 PKCS12 계정만 사용. SHA, 패키지, 버전, V2/V3, 단일 인증서 검사. Termux 실제 출력과 설치 UI 미검증|
|4.3 공식 동기화|IN_PROGRESS|공식 릴리스 0.8.0085 태그 2934f5b96a007afd4184a5e9f746e4599c1a9ca9 포함 확인. 공식 main 당시 a2b00854ff50ecc0d4bc2398aebd0368a6090d52와 공통 기준 e922a4ad2d1b83b38f9a2c8c64b88ba2974ae474. main에 등록. 최초 예약 실행 성공. 실제 새 태그의 후보 생성·검사 미확인|
|4.4 업데이트|IN_PROGRESS|인증서 서명 봉투, 앱별 캐시, 재전송 검사, 다운로드 크기·URL·해시·설치 직전 복사본 검사. 공개 게시와 실제 설치 미실행. Preview 전용 도구이며 stable 승격 불가|
|5 채팅|CODED|게임별 최대 60개 로컬 기록, 7일/30일/저장 끄기. 만료 정리는 대화 열 때 수행. 재질문은 입력창 복원 후 전송. 전체 대화 요약 및 회전 중 추론 이어가기 미지원|
|6 에이전트|IN_PROGRESS|앱이 부여한 숫자 ID만 허용. 최대 5회 추론 루프와 1회 형식 교정. 파일 도구, 세션 환경, 설정/모드 diff, 번역/복구 검토 화면. 게임별 단일 스칼라 변경 승인 대기를 저장하고 재개 시 파일을 재검증. 자동 재적용 금지. 여러 작업의 복원과 모든 후속 발화의 ID 연결 미완료. 경로 재검사와 NOFOLLOW_LINKS 사용. 상위 디렉터리 동시 교체에 대한 완전한 경합 방어 미검증|
|7.1 분석|IN_PROGRESS|깊이 32, 방문 2만, 검색마다 상위 16개 갱신. ZIP/JAR 중앙 디렉터리 최대 256개, UnityFS/UnityRaw 및 Unreal 표식, 엔진 단서와 확장자 탐지. 암호화 또는 엔진 번들 추출·수정 미지원. Crying Suns 실제 설치 구조 및 한국어 자산 미확인|
|7.2 최적화|IN_PROGRESS|SessionPrefs 실행 설정과 제한된 prefix DLL 존재 여부 조회. 게임 ID가 유효할 때 FPS 제한 변경과 한 단계 복원. 드라이버별 실측, 프레임 시간·온도 비교 미검증|
|7.3 한글 패치|IN_PROGRESS|properties, 문자열 객체 JSON(중첩 16단계), 한 줄 2열 CSV·TSV(인용 필드 지원), resources/string XML 부분집합. 대화에서 선택·초안 제작·중단 후 재개·변경 목록 확인 지원. DDKO1 키·원문 해시, 토큰·태그 검증, 기존 검수·저장·복원 경로. 복합 구조와 게임별 폰트·인코딩 보장 없음|
|7.4 모드|IN_PROGRESS|단일 대상 INI/CFG/JSON 스칼라 초안, 원본 다이제스트 검증, 백업·복원. 같은 파일에 최대 32개 순차 적용, 의존 관계·우선순위 기록 및 역순 복구. 파일 간 의존성, Steam 창작마당과 세이브 연동 미완료|
|8 모델|IN_PROGRESS|공유 Nanbeige Q6_K 유지. 강한 ETag와 정확한 Content-Range가 일치할 때 이어받기. 미지원 서버는 처음부터 받음. 실제 중단·복구·발열·게임 시작 시 RSS 회수 검증 필요. 기존 CPU 4스레드, mmap, Q8_0/Q5_1 KV, 4096/2048/1024, 출력 384, 180초, 50ms 확인. 6GB는 목표치|
|9 C–E|BLOCKED|S23+ 및 개인키 접근 없음. 별도 기기 확인 전 stable 금지. 원본 데이터 삭제·다운그레이드·새 개인키 생성 금지|

## 로컬 검증

- `python3 -B -m unittest discover -s tools/offline-ai -p 'test_*.py' -v` 4개 통과. 구형 및 V3 출력, 다중·불일치·공백, 잘못된 패키지, 변조 및 범위 밖 버전 차단.
- `bash -n` 서명 관련 스크립트, 워크플로 YAML 파싱, `git diff --check` 통과.
- 별도 브랜치에서 `python3 tools/offline-ai/test_upstream_sync.py` 실행. 최신 상태, 정상 병합, 충돌, 워크플로 변경 격리 통과. 원격 GitHub 호출은 대역으로 검증.
- 임시 PKCS12와 Java 서명, OpenSSL 검증, payload 변조 거절 확인. 표준 출력 리디렉션으로 Console을 잃던 문제 수정 후 재시험. 모의 aapt/apksigner/gh로 번들 생성부터 Preview 게시 후 SHA 비교까지 실행. 실제 사용자 인증서와 배포 서버를 사용하지 않음.
- [첫 단위 실행](https://github.com/jcy565/DroidDeck/actions/runs/50017015670)은 빈 환경변수로 Gradle 구성 실패. unit-tests.yml에서 잘못된 주입 제거. 후속 커밋으로 취소된 이전 실행은 통과 수에 포함하지 않음.

## Preview 23 수정 후 재검증

- [05679ea 빌드](https://github.com/jcy565/DroidDeck/actions/runs/50019534345)의 APK 컴파일은 성공했으나 Python 회귀 검사에서 test_build_and_tests_use_identical_generated_metadata가 실패했다. 공개 빌드에서 SGDB_API_KEY 자체를 제거했던 것이 원인이었다. cf935c6c3d09a4111c18d4a20826063ef4bcb3b1에서 두 워크플로에 빈 값을 명시하고 원본 테스트를 다시 실행했다. 개인 API 키는 포함하지 않았다.
- [cf935c6 실모델 검사](https://github.com/jcy565/DroidDeck/actions/runs/50023036476)에서 빈 인벤토리의 인사 질문에 잘못된 read_text 0 호출을 관측했다. d22ab50b0470f31fbb768039edd3e860705ac4a8에서 파일 후보가 없을 때 일반 대화 전용 프롬프트로 분리하고 잘못된 도구 호출의 읽기 전용 대체 답변 경로를 추가했다. 후보가 없는 게임은 FPS 변경도 채팅으로 제안할 수 없다.
- Preview 23 코드 기준은 [d22ab50](https://github.com/jcy565/DroidDeck/commit/d22ab50b0470f31fbb768039edd3e860705ac4a8)이다. 이 문서는 코드 빌드 이후의 기록이다.
- CI_VERIFIED · [ARM64](https://github.com/jcy565/DroidDeck/actions/runs/50023860440) · [실제 호스트 추론](https://github.com/jcy565/DroidDeck/actions/runs/50023860511/job/154203908325) · [Python 및 네이티브 회귀](https://github.com/jcy565/DroidDeck/actions/runs/50023860522/job/154204451905).
- 호스트 프로세스에서 번역 결과는 `게임 시작: {name}`, RSS 4,111,777,792 bytes. 파일 없는 모의 게임 인사에 한국어 응답 121.8초, RSS 4,126,146,560 bytes. 짧은 인사에도 장황하고 끝이 잘린 답변이 나왔다. 두 파일 중 올바른 `{"tool":"read_text","id":1}` 선택 22.3초, RSS 4,126,171,136 bytes. 실모델 시험은 추론 소스와 채팅 시스템 프롬프트를 사용했다. Android Binder 및 실제 게임 I/O는 이 시험 범위 밖이다.
- CI_VERIFIED · [단위 테스트](https://github.com/jcy565/DroidDeck/actions/runs/50023860531) · [JUnit 결과 ZIP](https://github.com/jcy565/DroidDeck/actions/runs/50023860531/artifacts/17102792218). ZIP의 SHA-256 대조 및 XML 집계 결과 6,390개 중 6,389개 통과, 실패 0, 오류 0, 건너뜀 1. RockstarTest.directLaunchPreservesArgumentsThroughTheWindowsBatchInterpreter는 Windows에서만 실행하는 기존 조건으로 제외됐다. 신규 GameAgentTest 4개, LanguageTableTest 1개, RuntimeReviewTest 2개, AiReleaseTest 1개 통과.
- CI_VERIFIED · [Build APK](https://github.com/jcy565/DroidDeck/actions/runs/50023860522) · [컴파일 및 패키징](https://github.com/jcy565/DroidDeck/actions/runs/50023860522/job/154207082078). 서명 대기 ZIP을 내려받아 GitHub artifact 다이제스트와 대조했다. 내부 APK 해시, 빌드 메타데이터, 매니페스트 패키지 문자열, DEX의 공개 핀, ARM64 라이브러리, 스크립트 원문 일치, GGUF 미포함을 확인했다. 이 검사는 개인키 설치 확인을 대체하지 않는다.

## Preview 24 검증

- 로컬에서 `python3 docs/ai/qa/termux_fixture.py` 실행. 정상 흐름 1건과 커밋, 해시, 입력·출력 인증서, 서명 도구, CI 결과, 저장 공간, 키 부재, 낮은 버전 오류 9건 통과. 임시 경로와 그에 따른 스크립트 해시를 사용했다. gh, aapt, apksigner, 설치 화면은 대역이다. 실제 서명 및 설치 증거가 아니다.
- CI_VERIFIED · [ARM64](https://github.com/jcy565/DroidDeck/actions/runs/50030772364) 및 [호스트 실모델](https://github.com/jcy565/DroidDeck/actions/runs/50030772374/job/154227635557). 번역 `게임 시작: {name}` RSS 4,111,745,024 bytes. 파일 후보 0개에서 “안녕하세요! 👋 한국어로 짧게 인사해 드릴게요.” 27.8초, RSS 4,126,208,000 bytes. 두 파일 중 settings.ini에 해당하는 `{"tool":"read_text","id":1}` 첫 시도 30.4초, RSS 4,126,187,520 bytes. 이전보다 인사 시간은 줄고 도구 선택 시간은 늘었다. 각 1회이며 기기 벤치마크나 실제 게임 변경 시험은 아니다.
- CI_VERIFIED · [단위 테스트](https://github.com/jcy565/DroidDeck/actions/runs/50030772396) · [결과 ZIP](https://github.com/jcy565/DroidDeck/actions/runs/50030772396/artifacts/17103993682) SHA-256 `95e414c911f8622d256ec772083cb211ffed3958ab2000fbe9542f888bd99ba5` 대조 후 XML 집계. 6,393건 중 6,392건 통과, 실패 0, 오류 0. 기존 Windows 전용 RockstarTest.directLaunchPreservesArgumentsThroughTheWindowsBatchInterpreter 1건 제외. AgentExtensionsTest의 검색·압축 메타데이터, 승인 대기 복구, 모드 2개 역순 복원 모두 통과.
- CI_VERIFIED · [Python 및 네이티브 회귀](https://github.com/jcy565/DroidDeck/actions/runs/50030772432/job/154228343768), [스토어](https://github.com/jcy565/DroidDeck/actions/runs/50030772432/job/154228343719), [Xbox ARM64](https://github.com/jcy565/DroidDeck/actions/runs/50030772432/job/154228343656).
- CI_VERIFIED · [APK 빌드](https://github.com/jcy565/DroidDeck/actions/runs/50030772432/job/154231089188) 성공. [빌드 정보 및 SHA-256](RELEASE_NOTES.md). ZIP과 APK CRC, GitHub ZIP 다이제스트, 내부 APK 해시, 패키지, 코드 24, AI 커밋, 공개 핀과 DEX, 스크립트 원문, ARM64 라이브러리, GGUF 미포함을 확인했다. META-INF 인증서 지문과 V2/V3 블록 존재를 확인했다. 기기의 apksigner 검증은 별도로 필요하다.
- BLOCKED · 개인키는 사용자의 Termux에만 있다. S23+의 실제 설치·데이터 유지 및 게임 실행, 공식 새 태그부터 서명 카탈로그 배포까지의 전체 운영 검증이 남았다. Preview 상태를 유지한다.

## Preview 25 · 기기 내 서명

- [78ab646](https://github.com/jcy565/DroidDeck/commit/78ab6464f2f198e4635b1629901d863654af3fa3) · P0.1–4, P5. AndroidManifest, app/build.gradle, UpdatesMenu, ui/{UpdatesPage,DeviceUpdatePanel}, update/{DeviceApk,DeviceKey,PreviewSource,SelfInstaller,UpdateWatch}, PreviewSourceTest, build.yml, tools/offline-ai/{DeviceApkSmoke.java,test-device-apk.sh,version-code}.
- CI_VERIFIED · [빌드 및 재서명](https://github.com/jcy565/DroidDeck/actions/runs/50034990736/job/154244973733). 실제 APK에 앱과 동일한 DeviceApk.java를 사용했다. 일회용 RSA 시험키로 V2/V3 재서명하고 Android SDK apksigner 검증 통과. 잘못된 핀과 변조 APK 거부. CI ZIP 해시와 APK 해시, CRC, 인증서 핀 포함 여부, ARM64 엔진 확인. [다운로드 및 설치 조건](RELEASE_NOTES.md).
- CI_VERIFIED · [JUnit](https://github.com/jcy565/DroidDeck/actions/runs/50034990747/artifacts/17106572237) ZIP SHA-256 `22976562c363912cbadffd4d8864124a135cf0c5fefc010707e4b56b321ba48c`. XML 6,396건 중 6,395건 통과. Windows 전용 RockstarTest 1건 제외. 실패 및 오류 0. [모델](https://github.com/jcy565/DroidDeck/actions/runs/50034990710), [ARM64](https://github.com/jcy565/DroidDeck/actions/runs/50034990708), [XR](https://github.com/jcy565/DroidDeck/actions/runs/50034990749) 성공.
- [공식 감시 예약 실행](https://github.com/jcy565/DroidDeck/actions/runs/50134355286) 성공. 공식 태그 0.8.0085 조회. 새 공식 후보의 실제 병합과 승격은 검증하지 않았다.
- BLOCKED · 실제 S23+에서 개인 P12 가져오기와 인증, GitHub API 및 nightly.link 다운로드, 권한·설치 승인, 실제 세이브와 모델 보존은 검증하지 못했다. stable 배포 보류.
- [QA 분기](https://github.com/jcy565/DroidDeck/tree/ai-device-signing-qa/tools/offline-ai/device-qa)에서 독립 Android 시험을 추가했다. [첫 실행](https://github.com/jcy565/DroidDeck/actions/runs/50246092691)은 sdkmanager 경로가 없어 실패했다. PATH를 수정한 [다음 실행](https://github.com/jcy565/DroidDeck/actions/runs/50246170009)은 AVD 위치 불일치로 실패했다. AVD 디렉터리를 명시하고 시작 오류 감지를 추가했다.
- CI_VERIFIED · [Android 14 가상 기기](https://github.com/jcy565/DroidDeck/actions/runs/50247047001/job/154973080538) · 496d5a460d48930bb179c37b190dfd06ac063c7f. 테스트 전용 앱에서 일회용 PKCS12 키를 Android Keystore로 가져와 비공개 키 인코딩을 내보낼 수 없는지 검사했다. 동일 DeviceApk.java로 시험용 버전 2를 V2/V3 서명했다. adb install -r을 실행한 뒤 버전 1에서 저장한 파일과 Keystore 인증서 지문을 확인했다. 시험 앱은 실사용자 데이터나 개인 인증서를 포함하지 않는다. 설치 확인 UI와 실제 세이브는 별도 검증이 필요하다.
- CI_VERIFIED · [공개 다운로드와 실제 APK 기기 서명](https://github.com/jcy565/DroidDeck/actions/runs/50247357548/job/154974081769) · 19dc7663c0f563150c0d508b3ef2dbbbc3d161e8. 러너의 Python 시험에서 공개 GitHub API의 동일 SHA 검사 4개와 빌드 정보, nightly.link로 받은 원본 ZIP 다이제스트 및 내부 APK 해시를 확인했다. 실물 Preview 25 APK를 Android 14 에뮬레이터로 보내 시험 앱 업데이트 후에도 유지된 시험 키로 재서명했다. REAL_APK_OK 후 Android SDK apksigner로 V2와 V3를 재검증했다. 이 APK는 설치 또는 배포하지 않았다. 앱의 Kotlin 네트워크 코드와 생체 인증 UI를 포함한 기기 전체 흐름은 미검증이다.

## Preview 26 · 대화에서 한글 패치 제작

- P2, P3.3, P5 · [0f1857c](https://github.com/jcy565/DroidDeck/commit/0f1857c30da2db6f97469625fe4dee7c3cbc0766)과 [7c82ee5](https://github.com/jcy565/DroidDeck/commit/7c82ee5537efa129c4c06d28a75e6a48750fbcca). files/{FolderUsage,GameAgent,GameAiPanel,GameCommandRouter,KoreanBuild,KoreanPatchDialog,LanguageTable}, KoreanBuildTest, tools/offline-ai/{version-code,chat_smoke.py}.
- 기존에는 propose_translation이 편집창만 열었다. 이제 명시적인 한국어 제작 요청을 별도로 감지한다. 설치 폴더 내 최대 2만 경로에서 엔진 표식과 언어 파일을 탐색하고, 수집한 후보 최대 256개 중 64개를 파싱한다. 기존 한국어 후보가 있으면 먼저 안내한다. 모델에는 상위 12개 파일 이름과 항목 수를 제시한다. 유일한 호환 파일만 있으면 모델 선택 실패 시 그 사실을 표시하고 해당 파일로 진행한다. 여러 파일에서 선택이 불명확하면 직접 선택을 요청한다.
- 로컬 용어집·기존 번역 재사용과 내장 추론을 조합한다. 한 번에 파일 하나, 최대 2,048항목. 3회 연속 실패하면 중단한다. 항목마다 프로젝트를 저장한다. 빈 항목, 한국어가 포함된 행과 문자 없는 행은 자동 초안에서 제외될 수 있다. 변경 내용을 다섯 개씩 보여 주고 사용자가 승인해야 게임 파일을 변경한다.
- [첫 모델 검사](https://github.com/jcy565/DroidDeck/actions/runs/50248527115)와 [첫 통합 시험](https://github.com/jcy565/DroidDeck/actions/runs/50248694121)에서 모델의 올바른 JSON이 Markdown 코드 블록 안에 있어 거절됐다. 단일 json 코드 블록의 바깥 표시만 제거하고 기존 도구 및 ID 검증을 적용했다. 추가 문장, 복수 명령, 중복 키, 범위 밖 ID 및 다른 도구 거부 시험을 추가했다.
- CI_VERIFIED · [실모델 통합 시험](https://github.com/jcy565/DroidDeck/actions/runs/50249231613/job/154980266311) · [시험 코드](https://github.com/jcy565/DroidDeck/tree/254cb082f66d1589801316d3e822d8bb159c781e). 7c82ee5와 동일한 KoreanBuild.kt 및 모델 검사 스크립트의 blob SHA를 대조했다. Linux 호스트에서 실제 고정 모델, 네이티브 추론, 앱 프롬프트와 Kotlin 파일 처리 코드를 연결했다. 시험 파일 1개를 모델이 선택해 Start game {name}을 게임 시작 {name}으로 번역하고 2개 용어를 재사용했다. 프로그램으로 승인 단계를 진행해 파일을 적용하고 원본 바이트 일치와 시험용 세이브 파일 불변을 확인했다. Gradle 캐시 중복 저장 경고가 있었고 시험은 통과했다.
- BLOCKED · 실기기 UI와 실제 게임에서의 표시, 폰트 및 게임별 인코딩은 미검증이다. 압축·암호화된 엔진 번들 재작성, 이미지 문자 교체, 임의 JSON 배열 및 혼합 데이터는 지원하지 않는다. 이 결과로 stable을 승격하지 않는다.
- CI_VERIFIED · [단위 테스트 ZIP](https://github.com/jcy565/DroidDeck/actions/runs/50250719308/artifacts/17206474709) SHA-256 `58ffe90384bcda6f118b00a0b03f2c5cf007e9f5cd7f9e6e40dd1a43169ddf0f` 확인 및 XML 집계. 6,401건 중 6,400건 통과. 실패 0, 오류 0, Windows 전용 RockstarTest 1건 제외. 신규 KoreanBuildTest 5건 모두 통과.
- CI_VERIFIED · [실모델](https://github.com/jcy565/DroidDeck/actions/runs/50250722866/job/154985163001) 호스트 인사 20.6초, 읽기 도구 선택 24.3초, 한글 패치 도구 선택 26.7초. 최대 RSS 4,126,236,672 bytes. [ARM64](https://github.com/jcy565/DroidDeck/actions/runs/50250719475), [빌드](https://github.com/jcy565/DroidDeck/actions/runs/50250719461/job/154987703245) 통과. DEVICE_APK_SIGN_PASS와 DEVICE_APK_TAMPER_REJECTED 확인. ZIP, APK 해시 및 CRC, 커밋, 코드 26, 패키지, 공개 핀, ARM64 라이브러리, 서명 도구 일치 확인. [릴리스 정보](RELEASE_NOTES.md).
