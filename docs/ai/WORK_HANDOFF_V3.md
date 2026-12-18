# DroidDeck AI — Work 개발 인계서 및 완료 기준 V3.0
작성일: 2026-12-17 (KST)  
대상: ChatGPT Work의 개발 에이전트 / 원작자 및 최종 승인권자: 사용자

## 최신 인계 · 2026-12-18 KST
- **한패 제작·복원 검증 및 통합:** 독립 작업 브랜치 `dot-ddko-review-restore`의 테스트 결과와 앱 파일을 대조한 뒤 `4b582ab099ee7419a1211e38d200aa2271f89df9`까지 기존 개발 브랜치에 fast-forward했다. main 변경 없음. [범위 검사](https://github.com/jcy565/DroidDeck/actions/runs/50298930167)와 [한패 시험 35건](https://github.com/jcy565/DroidDeck/actions/runs/50298930145)이 동일 앱 소스에서 통과했다. 실제 앱 화면을 사용한 Robolectric 시험 및 Linux 테스트 게임의 한글 표시·바이트 단위 복원·세이브 보존을 확인했다. 물리 기기, 시스템 문서 제공자, 실모델 번역, 상용 게임 한글 글꼴은 미검증이다. 통합 검증 브랜치 `dot-ko-review-apk-check`, 등록 SHA `73cae73850ffc7dbb2469c6ad451672597c4b518`, 다음 수신 허용 실행 [APK·회귀 50300133407](https://github.com/jcy565/DroidDeck/actions/runs/50300133407), [Android 단위 50300133471](https://github.com/jcy565/DroidDeck/actions/runs/50300133471), [중계 50300133476](https://github.com/jcy565/DroidDeck/actions/runs/50300133476). 공개 테스트키 검증용이며 릴리스하지 않는다.
- **21:56 KST 한글 패치 · CI_VERIFIED** — [최종 구현 7aadd16](https://github.com/jcy565/DroidDeck/commit/7aadd16bd3d34a86be71b6967d289788a787339b)에서 KoreanPatchDialog를 상단 닫기 버튼과 스크롤 본문이 분리된 전용 창으로 바꿨다. 검토 창이 열린 동안 GameAiPanel은 뒤쪽 채팅 목록을 배치하거나 스크롤하지 않는다. [격리 검증 272fcaf](https://github.com/jcy565/DroidDeck/commit/272fcaf95730c55ba12123e5f9b06c64772d092e)와 작업 브랜치의 app 트리가 `8ea39691aa2194fcbcbba23e2821a390fdbd3bff`로 같다. [범위 검사 성공](https://github.com/jcy565/DroidDeck/actions/runs/50298930167/job/155147701762), [한패 대상 35건 성공](https://github.com/jcy565/DroidDeck/actions/runs/50298930145/job/155147708445), [단위 시험 자료](https://github.com/jcy565/DroidDeck/actions/runs/50298930145/artifacts/17228252069). KoreanPatchFlowTest는 Robolectric API 34에서 AI 탭 채팅 → 초안 두 줄 검토 → .ddko 내보내기 → 별도 설치 폴더에서 가져오기 → 변경 미리보기 → 명시적 백업 후 설치 → 창 닫기와 재검색 → 원본 복원을 수행했다. 적용 전 미변경, 적용본과 복원본 전체 바이트, 단계별 바이너리 세이브 불변을 단언했다. 파일 선택 결과만 테스트 URI로 대체했다.
- **다음 확인** — 용어집을 사용한 시험이다. 실모델 추론, Android 실기기 설치·시스템 문서 선택기, 상용 게임 한글 글꼴·표시와 기기에서의 세이브 보존은 미검증이다. 다음은 허용된 ARM64 실기기에서 [같은 순서](DDKO_REVIEW_RESTORE.md)를 수행하고 실제 문서 제공자와 게임 재실행 시 표시, 패치 제거 뒤 표시를 대조한다. 이전 x86 번역 에뮬레이터는 재시도하지 않았다. 개발 브랜치와 main, 서명, 버전 예약, 배포는 변경하지 않았다.
- **한글 패치 검토와 복원 · Dot 독립 작업** — `40d1f54`에서 분기한 [dot-ddko-review-restore](https://github.com/jcy565/DroidDeck/tree/dot-ddko-review-restore)에 인계 문서만 변경된 `d7c29d2`를 병합했다. [0b6b813](https://github.com/jcy565/DroidDeck/commit/0b6b81325ab3babe4434c2bec820658628a24a14)에서 GameAiPanel에 모델 없이도 여는 **한글 패치 · 제작·가져오기·복원**을 추가했다. KoreanBuild가 완전히 번역된 파일을 기존 한국어판으로 오인해 목록에서 숨기던 문제를 수정했다. 같은 게임·경로·현재 적용본과 대조되는 백업이 있으면 복원 대상으로 남기고 재번역에서 제외한다. 다른 게임과 외부 변경은 KoreanBuildTest에서 거부한다. [검토표·실행 기록](DDKO_REVIEW_RESTORE.md)에는 Linux 숫자 맞히기 게임에서 확인한 원문과 치환 결과, 원본·복원본 바이트 일치 및 세이브 불변 증거를 수록했다.
- **기존 범위 검사 복구** — 이전 [실패 50291074947](https://github.com/jcy565/DroidDeck/actions/runs/50291074947)의 `00cd7f5`와 비교 SHA `0486aef602e64d9b83af4c82b9cd21febda6a59a`를 가져와 이전 두 diff 명령을 로컬에서 다시 통과했다. [검증 전용 변경 c1dcd9e](https://github.com/jcy565/DroidDeck/commit/c1dcd9e9dc42cec9f4d1d1e4d88113e353435434)는 `dot-ddko-review-check`에서만 이전 검증 워크플로를 사용하고 비교 SHA를 `git fetch --no-tags --depth=1 origin`으로 가져온다. [첫 범위 재검사 성공](https://github.com/jcy565/DroidDeck/actions/runs/50293186146/job/155128239764). build.yml과 unit-tests.yml은 유지했다.
- **화면 회귀 시험** — [첫 실행](https://github.com/jcy565/DroidDeck/actions/runs/50293186134/job/155128240924)에서 한글 패치 분석 메시지 연속 추가 직후 `LayoutNode should be attached to an owner`가 발생했다. [540c6e2](https://github.com/jcy565/DroidDeck/commit/540c6e27cadb3aa6122d8a4d72c65eaac18f5cb2)에서 여러 스크롤 요청을 한 번으로 묶고 다음 화면 프레임에 처리했다. Robolectric API 34에서 같은 예외는 재발하지 않았으나 검토 창을 열 때 [자동 시계](https://github.com/jcy565/DroidDeck/actions/runs/50294735549/job/155133486271)와 [수동 시계](https://github.com/jcy565/DroidDeck/actions/runs/50296233938/job/155138572630) 모두 Compose 유휴 대기 60초 제한에 걸렸다. [API 28 환경](https://github.com/jcy565/DroidDeck/actions/runs/50297564323/job/155143072074)에서도 같은 대기가 발생했다. 특정 OS 버전이 원인이라고 단정할 수 없다.
- **21:12 KST 작업 인계:** 1회 한도 확인에서 Work/Codex 5시간 창이 복구됐다. 기존 Codex 스레드는 메시지 수신 불가였고, 새로 시작된 실행도 제품 구분상 Codex가 아니라 Dot이었다. 따라서 Codex 위임 성공으로 기록하지 않고 GPT-6.3 Astra(높은 추론)의 Dot 작업으로 대체 진행한다. 독립 작업 브랜치에서 한패 형식 검증의 얕은 체크아웃 오류와 사용 흐름을 맡겼으며, 기존 개발 브랜치와 중복 수정하지 않는다. 정기 예약·추가 비용 없음.
- **한패 형식 검사 · 단위 시험 통과:** 원문 변수만 확인하고 저장하면 일부 INI 주석 기호·CSV 수식 형태·XML 기호가 늦게 렌더 단계에서 실패해 다른 정상 번역까지 막을 수 있었다. `dd7bbae`까지 수동 저장, AI 초안, 일괄 번역, 가져오기와 검토에 공통 형식 검사를 추가했다. 예전에 저장된 잘못된 번역은 보관하고 사용자에게 표시하되, 내보내기와 설치에서는 제외한다. 정상 번역은 계속 제작·설치할 수 있다. 새 회귀 시험은 잘못된 INI 초안을 격리하고 정상 항목을 렌더한다. 검증 브랜치 `dot-korean-format-check`, SHA `00cd7f549e32530184688efca64a59db3604f29b`. 다음 수신 허용 실행: [중계 50291074850](https://github.com/jcy565/DroidDeck/actions/runs/50291074850), [검증 범위 확인 50291074947](https://github.com/jcy565/DroidDeck/actions/runs/50291074947), [한패 단위 시험 50291074895](https://github.com/jcy565/DroidDeck/actions/runs/50291074895). 앱 모듈과 대상 단위 시험은 성공했지만 검증 범위 작업은 8커밋 깊이의 얕은 체크아웃에 비교 대상 SHA가 누락되어 `fatal: bad object`로 실패했다([로그](https://github.com/jcy565/DroidDeck/actions/runs/50291074947/job/155121073195)). 비교 대상 커밋을 가져와 같은 비교를 다시 수행할 것. 검사 기준을 없애지 않는다.
- **한글 패치 INI 지원 · CI_VERIFIED:** 언어 파일로 식별되는 일반 INI만 추가했다. 섹션과 키 이름, UTF-8 BOM, CRLF, 주석, 공백, 빈 항목과 숫자·불리언 설정은 유지한다. 중복/겹치는 키, 인라인 주석 및 따옴표·여러 줄 등 애매한 INI 문법은 거부한다. `e6544c0`에 탐색→초안→`.ddko` 직렬화/읽기→백업 후 적용→원본 바이트 복원 및 게임 설정·세이브 불변 테스트를 추가했다. 검증 일회용 브랜치 `dot-korean-ini-check`, 전체 SHA `2d6a1746684c6ed83d211bd3d9b4400a854d918c`. 다음 수신 허용 실행: [검증 범위 확인 50287900970](https://github.com/jcy565/DroidDeck/actions/runs/50287900970), [중계 50287900858](https://github.com/jcy565/DroidDeck/actions/runs/50287900858), [한패 단위 시험 50287900980](https://github.com/jcy565/DroidDeck/actions/runs/50287900980). [20:48 KST 시험 로그](https://github.com/jcy565/DroidDeck/actions/runs/50287900980/job/155110391148)에서 새 INI 두 테스트 포함 대상 시험 통과, 테스트용 세이브·설정 무변경과 원본 바이트 복원 확인. 앱 모델이나 물리 기기에서 이 형식을 적용한 결과는 아직 없다.
- **사용자 우선순위 변경 (20:39 KST):** 당분간 한글 패치만 집중한다. 모드 제작·창작마당 연동과 관련 작업은 보류하며 기존 지원 코드를 지우지 않는다. 최우선 기준은 게임 내 언어 파일 발견 → 한글 초안 작성·검토 → 내보내기/가져오기 → 원본 백업과 명시적 적용 → 원본 복원이다. 실시간 번역은 만들지 않는다. 실제 기기 검증을 별도로 남기며, 이미 시작된 모델 다운로드 복구 검증은 한패의 내장 AI 전제 조건에 해당하므로 종료 결과만 확인한다.
- **모델 다운로드 복구 · CI_VERIFIED:** 다운로드가 100%였으나 최종 저장 전 앱/게임 상태가 바뀌면 종전 로직은 `.part`를 이어받지 못하고 전체 모델을 다시 받았다. `b48a830`에서 완성 크기의 `.part`를 네트워크 전에 검사하고, 지정된 SHA-256과 맞을 때만 기존 설치 경로로 옮긴다. 크기·해시가 틀리면 기존 다운로드 경로를 사용한다. `7451f50`에 정상·누락·잘못된 크기/해시·중간 취소 시 데이터 보존 테스트를 추가했다. 검증 커밋 `5e0609f116986f15fb80acd95190188448943fdd` / `dot-ai-model-recovery-check`의 APK/단위 테스트를 시작했다. 다음 수신 허용 실행 [APK·회귀 50287181683](https://github.com/jcy565/DroidDeck/actions/runs/50287181683), [Android 단위 50287181563](https://github.com/jcy565/DroidDeck/actions/runs/50287181563), [중계 50287181524](https://github.com/jcy565/DroidDeck/actions/runs/50287181524). 21:00 기준 두 실행 모두 성공했다. 실제 휴대폰에서 3.7GB 다운로드를 중단했다 복원한 것은 아니다.
- **Android 첫 화면 · 에뮬레이터 한계 보류:** [진단 로그](https://github.com/jcy565/DroidDeck/actions/runs/50286512181/job/155105711599)에서 부팅된 `system_server`, 실제 APK 설치, `FrontEndActivity` 콜드 스타트 및 resumed 상태까지 반복 확인됐다. 이후 프로세스 유지 확인 중 `adb shell pidof`가 12초 제한에 걸렸고, 가상 기기는 ADB 목록에 남아 있었으나 수집된 로그에 앱 크래시는 나타나지 않았다. 앱 안정성이나 에뮬레이터 원인을 확정할 수 없어 동일한 x86 번역 에뮬레이터 재시도를 중단하고 모델 다운로드 코드 개발로 이동했다. 지속 렌더링·채팅 응답은 기기 또는 다른 환경에서 재검증한다.
- **Android 첫 화면 · 종료 지점 진단 중:** [20:32 KST 완료 이벤트](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7839098565) 후 [실행 로그](https://github.com/jcy565/DroidDeck/actions/runs/50285885772/job/155103611432)를 확인했다. 같은 APK의 차가운 시작·`FrontEndActivity` 진입은 재현됐지만 첫 화면을 유지했다는 증거가 생기기 전에 ADB가 다시 `error: closed`로 연결을 끊었다. 원인 없이 성공으로 바꾸지 않는다. 정확한 실패 단계, 부팅된 게스트의 생존 여부, 앱/게스트 크래시 로그를 수집하도록 `6825acf16fad576ee372043bcb16166d2ce94b0b`(`dot-android-smoke-53ec3e5`)에서 한정 진단을 시작했다. 다음 수신 허용 실행 [Android 50286512181](https://github.com/jcy565/DroidDeck/actions/runs/50286512181), [구문·가드 50286512151](https://github.com/jcy565/DroidDeck/actions/runs/50286512151), [중계 50286512241](https://github.com/jcy565/DroidDeck/actions/runs/50286512241). 반복 오류에 동일한 재시도만 계속하지 않는다.
- **실제 에뮬레이터 설치·런처 진입 확인:** [20:28 KST 완료 신호](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7839010384) 뒤 [실행 로그](https://github.com/jcy565/DroidDeck/actions/runs/50285353644/job/155101768919)를 직접 확인했다. API 35 x86_64 이미지가 ARM64 호환을 보고했고, 동일한 APK를 실제 설치(`Success`)한 뒤 콜드 스타트가 `Status: ok`로 `FrontEndActivity`에 진입했다. 그 뒤 `error: closed`로 전체 스모크는 실패했고 접근성 트리는 확인되지 않았다. 결과를 완화하지 않고, 실제 포그라운드 지속·렌더링 레이어·PNG 캡처와 접근성 트리 검사를 구분해 각각 증거를 남기도록 `c304e9b8b196f5d44ba3efc1110a015951304a13` (`dot-android-smoke-53ec3e5`)에서 재검증한다. 다음 수신 허용 실행: [Android 50285885772](https://github.com/jcy565/DroidDeck/actions/runs/50285885772), [기기 거부·구문 50285885522](https://github.com/jcy565/DroidDeck/actions/runs/50285885522), [중계 50285885529](https://github.com/jcy565/DroidDeck/actions/runs/50285885529). ARM64 번역 에뮬레이터 결과이며 기기 내 AI 답변·개인키 업데이트는 미검증이다.
- **Android 첫 실행 · 오프라인 준비 수정:** [20:24 KST 완료 댓글](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7838936073)에서 AVD 등록 수정 후 실제 부팅(30.248초)을 확인했다. [실패 로그](https://github.com/jcy565/DroidDeck/actions/runs/50284981370/job/155100501753)의 `Can't find service: phone`은 이 이미지의 모뎀 없는 환경에서 `svc data disable`을 호출한 오류이며, 여전히 APK 설치 전이다. 연결 서비스에서 비행기 모드를 활성화하고 Wi-Fi를 끈 값을 검증한 후에만 같은 APK를 설치하도록 `e9349c9914cd862cdaf99002081f5870664f29a8`에 수정했다. 다음 수신 허용 실행은 [Android 첫 실행 50285353644](https://github.com/jcy565/DroidDeck/actions/runs/50285353644), [실기기 거부 가드 50285353815](https://github.com/jcy565/DroidDeck/actions/runs/50285353815), [중계 50285353596](https://github.com/jcy565/DroidDeck/actions/runs/50285353596)이며 브랜치는 `dot-android-smoke-53ec3e5`다. 물리 기기 차단 테스트는 계속 통과했다.
- **Android 첫 실행 재시도 · 시험 환경 수정:** [20:22 KST 완료 댓글](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7838885200)의 실제 결과를 확인했다. CLI·다운로드·KVM 확인은 통과했으나 [첫 실행 로그](https://github.com/jcy565/DroidDeck/actions/runs/50284040042/job/155097300442)에서 emulator가 SDK가 만든 AVD를 찾지 못해 APK 설치 전에 실패했다. 실기기 거부 가드는 통과했다. 앱 오류로 분류하지 않는다. 생성과 실행에 같은 임시 `ANDROID_AVD_HOME`을 지정하고 `emulator -list-avds`에서 등록을 검사하며, 프로세스 종료를 부팅 대기 루프에서 즉시 감지하도록 변경했다. 수정 커밋 `6d97d79cb716696ad7dcec9db38d8b750e226afd` (`dot-android-smoke-53ec3e5`)를 제출했다. 다음 수신 허용 실행은 [Android 첫 실행 50284981370](https://github.com/jcy565/DroidDeck/actions/runs/50284981370), [실기기 거부 가드 50284981508](https://github.com/jcy565/DroidDeck/actions/runs/50284981508), [중계 50284981515](https://github.com/jcy565/DroidDeck/actions/runs/50284981515)이다. 동일한 APK 및 검사 기준을 유지했다.
- **Android 첫 실행 · 시험 시작:** 20:15 KST [APK 감사 완료 이벤트](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7838732753)로 자동 재개했다. 전용 일회용 API 35 에뮬레이터에서 동일 해시의 APK를 설치하고 기본 런처가 포그라운드에 진입·유지하며 접근성 UI 노드가 나타나는지 확인한다. 루틴은 실제 기기나 앱이 이미 설치된 환경을 거부하고, ARM64 호환을 보고하지 않는 에뮬레이터도 설치 전에 멈춘다. 아직 채팅·실모델 응답·개인키 업데이트를 증명하는 시험은 아니다. 다음 수신 허용 커밋 `819f15dd203a51efbc542be3f7e3411b817547c5` (`dot-android-smoke-53ec3e5`): [Android 첫 실행 50284040042](https://github.com/jcy565/DroidDeck/actions/runs/50284040042), [실기기 오조작 방지 50284040067](https://github.com/jcy565/DroidDeck/actions/runs/50284040067), [중계 50284039896](https://github.com/jcy565/DroidDeck/actions/runs/50284039896). 앱·공식 브랜치·개인 데이터는 건드리지 않았다.
- **실제 APK 독립 감사 · CI_VERIFIED:** `verify_bundle.py --android-build-tools <SDK build-tools>`는 ZIP/증거의 무결성을 확인한 뒤 APK만 임시 경로에 꺼내 해시를 다시 확인하고, 실제 Android 패키지·versionCode, ARM64 ELF 엔진, GGUF 미포함, 공식 앱 충돌 검사, 고정된 공개 CI 테스트 인증서를 확인한다. 쓰는 대상은 임시 파일뿐이며 설치·개인키 서명은 하지 않는다. 새 회귀 테스트 3개는 잘못된 매니페스트·APK·인증서 거부를 확인한다. 다음 수신 허용 커밋 `83bba6b3d1530a62eaa90c1ded8b33d286338b11` (`dot-apk-audit-53ec3e5`), [실제 APK 감사 50283718726](https://github.com/jcy565/DroidDeck/actions/runs/50283718726), [검사도구 단위 50283718666](https://github.com/jcy565/DroidDeck/actions/runs/50283718666), [중계 50283718673](https://github.com/jcy565/DroidDeck/actions/runs/50283718673). APK 출처는 위 `50278779425`의 정확한 ZIP이다. 검증기 11개 테스트가 통과했고, 받은 ZIP으로 실제 `com.droiddeck.launcher.ai`/`versionCode 28`, ARM64 엔진, 고정 공개 CI 인증서를 독립 확인했다. 실제 사용자의 개인키·Galaxy 설치 검증은 아니다. 다음 기능 검증은 설치/첫 화면/채팅 진입의 Android 에뮬레이터 통합 테스트이며 ARM64 실모델 실행과 실제 Galaxy 업데이트는 별도다.
- **CI 종료 후 자동 재개 · 실증 완료:** 19:42 KST, GitHub Actions가 [완료 댓글](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7837994326)을 게시했고 사용자 메시지나 정기 예약 없이 Dot이 호출되었다. 댓글 발신 봇과 두 실제 실행의 커밋·종료 결과를 별도로 대조한 뒤 작업을 재개했다. 5시간 Work/Codex 할당량 0%, 추가 크레딧 0이어서 이번 후속 작업은 Dot에서 직접 진행했다. 초안 PR은 중계만 하며 병합하지 않는다.
- **후속 검증 · 시작:** `dot-apk-verify-v2` / `53ec3e5554dfb8be619a1e4b2f5daecbd29b7fe3`에 검증 전용 `dot-isolated-build.yml`, `dot-isolated-unit-tests.yml`, `dot-ci-completion-relay-v2.yml`을 추가하고 푸시했다. 원래 `build.yml`과 `unit-tests.yml`의 Git blob SHA는 기준과 각각 동일하다. 기존 회귀 테스트는 수정하지 않았고 별도 표준 러너에서 다시 수행한다. 이전 테스트 APK ZIP의 ZIP/APK 해시와 빌드 기록도 별도 CI 작업에서 확인한다. 앱 구현, 릴리스, 기본 브랜치, 개인 서명은 변경하지 않았다. 다음 수신 허용 실행은 [APK/회귀 50278779425](https://github.com/jcy565/DroidDeck/actions/runs/50278779425), [Android 단위 50278779287](https://github.com/jcy565/DroidDeck/actions/runs/50278779287), [중계 50278779390](https://github.com/jcy565/DroidDeck/actions/runs/50278779390)이다. 이벤트 수신 시 위 전체 SHA와 브랜치로 GitHub에 각각 대조한다. 20:13 KST [두 번째 완료 신호](https://github.com/jcy565/DroidDeck/pull/4#issuecomment-7838682233)로 자동 재개를 확인했다. Android 단위·APK 빌드·Python/native 회귀가 모두 성공했다. [새 APK ZIP](https://github.com/jcy565/DroidDeck/actions/runs/50278779425/artifacts/17219359292) 서버 SHA-256은 `f4b4f11111bb8323d851bb2f7a4ac0e250ba412152c98b76165d7bcebf1fedcc`이며 헤드가 `53ec3e5554dfb8be619a1e4b2f5daecbd29b7fe3`와 일치한다. 이제 ZIP을 다운로드한 뒤 패키지·실제 코드·내장 ARM64 엔진과 Android 서명을 읽기 전용으로 재검증한다. 설치 또는 개인키 서명은 하지 않는다.
- **APK 수령 전 검사 도구 · CODED:** `tools/offline-ai/verify_bundle.py`는 APK를 설치하거나 서명하지 않고 다운로드 ZIP을 확인한다. `python3 tools/offline-ai/verify_bundle.py droiddeck-apk.zip --commit <검증 브랜치 전체 SHA> --run <빌드 실행 ID> --artifact-sha256 <GitHub artifact digest>`로 ZIP·APK 해시, 빌드 커밋/실행 번호, AI 패키지 및 공개 인증서 핀 기록을 대조한다. 실제 업데이트 후보에만 `--installed-code <현재 버전 코드>`를 추가해 같거나 낮은 버전을 거절한다. 합성 ZIP 검증과 기존 서명 회귀 테스트 합계 8건 통과. 진행 중인 CI의 실제 ZIP 및 Android 서명·설치는 별도 확인이 필요하다.
- **Android 검증 시작:** 개발 커밋 `7170a8e`에서 소스·버전·서명 설정을 그대로 두고, 검증 워크플로 두 파일만 바꾼 격리 브랜치 `dot-apk-check-7170a8e`(`c8f571f`)를 만들었다. [APK 빌드](https://github.com/jcy565/DroidDeck/actions/runs/50274300945)와 [Android 단위 테스트](https://github.com/jcy565/DroidDeck/actions/runs/50274300917)가 시작됐다. Android 단위 테스트와 APK 컴파일은 성공했으나 전체 판정은 회귀 작업 3건 실패로 실패했다. 테스트키 APK ZIP은 [artifact 17216899119](https://github.com/jcy565/DroidDeck/actions/runs/50274300945/artifacts/17216899119)로 생성됐다. 서버가 기록한 ZIP SHA-256은 `41bf0c7702f9e305e7d7794e2d627a04e42149acc4da986ec2c03793f8ca386a`이며 [독립 검증 작업](https://github.com/jcy565/DroidDeck/actions/runs/50278779425/job/155079418321)이 다운로드한 ZIP·APK의 해시 및 빌드 증거를 대조했다. `versionCode 28`인 CI 후보 확인까지 통과했다. 실제 Android 서명 대조·개인키 업데이트·실기기 검증은 아직 수행하지 않았다. [Python/native 회귀 작업](https://github.com/jcy565/DroidDeck/actions/runs/50274300945/job/155064819745)에서 `test_ci_checks` 3건이 격리용 변경으로 없어진 `components-runner`, `sign`, `pull_request`를 찾지 못했다. 앱 실패와 구분한다. 후속 검증에선 테스트가 읽는 원래 두 워크플로의 내용을 유지하고 별도 파일명에 격리 검증용 워크플로를 배치하여, 같은 회귀 테스트를 수정하거나 건너뛰지 않고 다시 실행한다. 공개 저장소의 표준 GitHub 러너만 사용한다. 개인 서명·카탈로그·공지·릴리스 작업은 제거했고, 개발 브랜치의 워크플로는 건드리지 않았다. 생성되는 파일은 테스트키 검증용이다. 버전 코드를 새로 예약하지 않았으므로 실사용 업데이트로 제시하지 않는다.
- **작업 운영:** Codex 사용 가능할 때는 Codex가 개발하고, 한도에 걸리면 Dot 클라우드에서 직접 이어간다. 추가 결제 없이 같은 작업 브랜치와 인계서를 사용한다. 동시에 같은 파일을 수정하지 않고, 작업 주체가 바뀔 때 최신 HEAD와 실제 테스트 결과를 확인한다. 정기적으로 개발을 다시 띄우는 방식은 사용하지 않는다.
- **P1/P2 실모델 확인:** 클라우드 Linux에서 고정 Nanbeige4.3-3B Q6_K의 크기와 SHA-256을 확인하고, 앱 C++ 추론 소스와 지정된 llama.cpp 커밋으로 빌드했다. `chat_smoke.py`의 7개 사례가 통과했다. 빈 폴더 한국어 인사, 설정 읽기, 언어 표, 이미지/압축팩/모드 후보(번호 1/2/1), 한 줄 번역(`게임 시작: {name}`)이다. 최고 RSS 4,144,283,648 bytes, 리소스 선택 5.2~5.7초. Android 측정이 아니다.
- **추가 구현:** 리소스 선택의 내장 추론 출력은 숫자 한 자리로 제한한다. 직접 지정된 파일이 하나면 모델을 호출하지 않고, 후보 없음·중복 이름은 다른 파일을 추측하지 않는다. 번역 모드는 첫 번째 내용 줄에서 출력을 끝내어 변수 설명이 번역문에 섞이지 않게 한다. 후보 번호와 프롬프트 경계에 대한 호스트 JUnit 7건 통과. Android 전체 빌드, 앱의 실제 한패 적용·복원 및 개인키 업데이트 E2E는 여전히 미검증이다. 다음은 같은 커밋의 Android APK와 기기 결과를 확인하는 일이다.
- **P2 리소스 선택 · CODED:** [Preview 28 실모델 로그](https://github.com/jcy565/DroidDeck/actions/runs/50260018719/job/155016076746)에서 일반 인사·읽기 호출·언어 파일 선택까지 진행한 뒤 이미지 파일 선택에서 실패했다. 모델은 메뉴 파일을 언급했지만 설명과 예상 밖 필드를 섞은 JSON을 반환했다. 리소스 화면에서 작업 종류를 먼저 고정하고 내장 모델은 목록에 있는 파일 번호 하나만 고르게 분리했다. 형식이 틀리거나 후보를 특정하지 못하면 파일을 자동으로 선택하지 않고 직접 선택을 안내한다. 요약 응답과 일반 채팅의 도구 호출 형식은 그대로다.
- **검증:** `ResourceSelectionTest` 호스트 JUnit 2건 통과. 모의 모델로 전체 채팅 검사 스크립트가 올바른 선택을 통과시키고 위 형태의 응답은 거절함을 확인했다. 실모델 검사는 같은 후보를 계속 검증하되 새 번호 선택 프롬프트를 사용하도록 변경했다. 이 브랜치의 실모델·APK·실기기 테스트는 아직 실행하지 않았다. 다음은 고정 모델로 세 리소스 시험을 다시 실행하고, 실제 모델이 모호한 경우 앱에서 수동 선택으로 이어지는지 확인하는 것이다.
- **P3.3 후속 · CODED:** 문자열 배열로 저장된 JSON 대사를 스캔하고 한글 초안을 만들 수 있다. 루트 배열과 객체 내부 문자열 배열을 지원하며 번호·빈 항목·원본 서식은 보존한다. 원문과 번호가 맞지 않는 기존 초안은 적용하지 않는다. 숫자·객체 등과 섞인 배열 및 겹치는 경로는 거절한다. 호스트 검증 23건 통과(배열 파싱·서식 보존·지원하지 않는 배열 거절·스캔에서 초안까지 포함). Android 검증은 아래와 동일하게 남아 있다. 빌드 환경이 갖춰지면 `./gradlew -PskipRust=true :app:testDebugUnitTest --tests '*LanguageTableTest' --tests '*KoreanBuildTest'`를 먼저 실행한다.
- **작업 브랜치:** `dot-ai-localization-json-fix`. `ai-quality-apk-check`의 Preview 28 (`4d82b83`)에서 분기했다. 기존 AI 브랜치와 `main`은 변경하지 않았다. 이어서 병합할 때는 최신 AI HEAD와 먼저 비교한다.
- **P3.3 · CODED:** [이전 커밋](https://github.com/jcy565/DroidDeck/commit/e816a2ae5aec18266ce3f9287ed3efe32eb2d605)은 JSON 대사의 이스케이프된 따옴표와 유니코드를 처리하고, 파일명을 직접 지정했을 때 접미사가 비슷한 다른 파일을 고르지 않도록 했다. 이번 변경은 빈 문자열이나 빈 객체가 섞인 언어 파일에서도 나머지 대사를 번역한다. 빈 값·빈 객체는 그대로 두며, 중복 키·충돌하는 경로·실제 번역 항목이 없는 파일은 계속 거절한다.
- **검증:** `LanguageTableTest`, `KoreanBuildTest`, `KoreanPropertiesTest`, `KoreanDraftsTest`를 호스트 Kotlin/JUnit에서 20건 통과했다. Android 전용 모드 경로는 대역을 썼고 모델 출력은 시험값으로 넣었다. 시험 파일의 패치 적용·바이트 단위 원복·시험용 세이브 불변을 확인했다. Android 앱이나 실모델 검증 결과가 아니다.
- **APK · BLOCKED:** Gradle 8.10.2는 실행됐지만 이 환경에서 Kotlin/Android Gradle 플러그인 의존성을 받지 못해 `:app:assembleDebug`까지 완료하지 못했다. 이 브랜치에서 CI 빌드나 배포를 시작하지 않았다. 다음 실행에서는 지원되는 빌드 환경에서 정확한 커밋의 APK와 빌드 로그를 먼저 확인한다.
- **실기기 완료 기준:** 게임 상세에서 자연어 한패 요청 → 대사 파일 선택 → 초안 확인 → 승인 후 적용 → 원복. 별도로 동일 개인 인증서로 업데이트하고 저장된 게임·세이브·설정·모델이 남는지, Termux 재서명이 필요 없는지 확인한다. 개인키·게임 데이터는 저장소에 올리지 않는다. 두 흐름을 통과하기 전에는 설치나 업데이트 완료라고 보고하지 않는다.

## 0. 최우선 지시
공식 DroidDeck의 기능을 유지하면서 실제로 작동하는 게임 전문 내장 AI 에이전트와 지속 가능한 업데이트 체계를 완성한다. 기존에 구현한 메뉴나 코드의 존재만으로 완료를 주장하지 않는다. 각 단계에서 실제 파일을 수정하고 테스트한 뒤 GitHub에 검증 가능한 커밋을 남긴다. 사용자가 요청한 것은 단순 채팅, 키워드 분류기, 번역기 또는 미리 정해진 버튼의 모음이 아니다. 사용자가 자연어로 원하는 결과를 말하면 AI가 환경을 조사하고 적절한 도구를 선택하여 안전하게 작업을 수행하는 앱이다.
중간 단계마다 사용자에게 개발 여부를 재질문하지 않는다. 기술적 선택은 위임받았으나 데이터 삭제, 비밀키 전송, 비용 발생, 보호 장치 해제 등은 위임 범위가 아니다. 충돌, 실패, 접근권한 부족, 실기기 부재를 숨기지 않는다. 실제 도구와 권한이 허용하는 작업을 계속 수행하고 검증 로그를 기록한다. 백그라운드 작업을 할 수 없는 실행 환경에서 완료를 약속하지 않는다. 최종 실기기 테스트 전에는 완성품이라 부르지 않는다.

## 1. 저장소 및 확인된 기준점
- 저장소: https://github.com/jcy565/DroidDeck (공개 저장소, 비밀정보 금지)
- 공식 upstream: https://github.com/Droid-Deck/DroidDeck
- 현재 AI 개발 브랜치: ai-quality-apk-check. 먼저 최신 HEAD와 작업 중인 Work의 변경사항을 확인한다. main이나 다른 개발 브랜치를 덮어쓰지 않는다.
- 기준 코드 커밋: 97065eac25f75739fdb6479dbfdc12acc9f138c7 (Add real local game chat with history and visible inference errors).
- 직전 커밋 b93f561e2c1f746e5e8eeb095d0b2dda95fb7366: OfflineAi의 별도 chat 프롬프트 추가.
- 이전 설치 APK 기준점: 504adc32923690a4d5529f8c53dcc3a9ae869bcb (빌드와 단위 테스트 트리거 일치 수정).
- 과거 작업: ai-simple-rebuild, ai-quality-first-models. 참고용이며 그 브랜치로 무조건 되돌리지 않는다.
- 2026-12-17 확인: 최신 코드 기준 단위 테스트 run 49790721959 성공, APK 빌드 run 49790722072 성공. APK artifact 16996911226 (117,516,008 bytes, ZIP), 팩 artifact 16997105874. https://github.com/jcy565/DroidDeck/actions/runs/49790722072/artifacts/16996911226
- 최신 빌드는 CI의 테스트키 서명본이지 사용자 개인키 서명 완료본이 아니다. 이 APK가 사용자 기기에 설치되었거나 실제 채팅을 통과했다는 증거는 없다.
- 기존 모델 검사: ARM64 native run 49518223248 성공, PC 모델 smoke run 49518880520에서 번역 결과 '게임 시작: {name}', peak RSS 4,111,785,984 bytes. PC 결과는 스마트폰 성능 보장이 아니다.
- 사용자 기기: Galaxy S23+ SM-S916N, Snapdragon 8 Gen 2 / Adreno 740, RAM 8GB, Android 17로 보고됨. 실제 모델 추론 프로세스 RSS 목표 6,000,000,000 bytes 미만. 게임 실행 시 AI 중지 및 메모리 회수.
- 기존 AI 패키지 com.droiddeck.launcher.ai, 공식 패키지 com.droiddeck.launcher. AI 앱의 이름/서명/데이터 경로 호환성 유지 필수.

## 2. 사용자 불만과 현재 코드의 한계
사용자가 설치한 AI 버전에서 Crying Suns (Epic Games) 상세 화면의 DroidDeck AI 탭은 표시되었으나 지원하는 파일을 찾지 못해 작업이 진행되지 않았다. 어두운 배경에 검은 글씨가 표시됐다. 입력란은 사실상 GameCommandRouter 키워드 분류기에 연결된 명령창이었고 파일 후보가 없는 경우 실제 LLM 응답이 없었다.
최근 커밋은 GameAiPanel에서 'AI에게 보내기' 버튼, 실제 OfflineAi.analyze(..., chat=true) 호출, 최근 대화 6개 일부 전달, 오류 표시, LocalContentColor 보정을 추가했다. 그러나 이는 읽기 전용 초기 채팅이다. remember(root)의 대화 기록은 화면 재구성/앱 재실행 시 영속성을 보장하지 않으며 파일 인벤토리는 기존 제한된 후보 목록 위주이다. 도구 선택은 여전히 별도 키워드 라우터와 '파일 작업 시작'에 의존한다. 실제 기기 입력·키보드·스크롤·대비·취소·모델 답변 테스트도 남아 있다. 모델 설치를 해도 파일 처리의 근본 제약은 남는다.
기존 FolderUsage.inspect는 10,000개 방문, 깊이 32, 입력 후보 64개 등의 상한과 특정 이름/경로 필터를 사용한다. GameCommandRouter는 번역 properties, 최적화 ini/cfg, 모드 ini/cfg/json, 진단 log 등만 선택한다. KoreanPatchDialog는 properties 어댑터, ModStudio는 기존 스칼라 데이터 수정 중심이다. Unity/Unreal 등 자산·아카이브, 게임별 구조, Proton prefix 등의 범용 분석은 완료되지 않았다. 이를 모든 게임 호환이라고 표시하지 않는다.

## 3. 코드 탐색 지도 (실제 확인한 경로)
Kotlin 기본 디렉터리 app/src/main/java/com/droiddeck/launcher/
- ui/GameDetail.kt: 게임 상세 탭 정의. aiRoot = installed?.folder ?: game?.gameFiles. 폴더를 인식하고 shortcutPicker가 아닐 때 DroidDeck AI 탭. GameAiPanel 호출.
- ui/LibraryPage.kt: 라이브러리에서 GameDetail 진입.
- files/GameAiPanel.kt: 현재 입력/채팅, 스캔, 모델, 기존 도구 진입. 새 채팅 중심 UI의 출발점.
- files/OfflineAi.kt: ChatML 프롬프트, 실제 로컬 추론, 메모리 검사, 모델 시험. chat 분기 및 기존 translation/mod 분기 유지.
- files/AiModelPanel.kt, AiModelCatalog.kt, HighQualityAiModel.kt: 모델 다운로드, 검증, 후보 활성화, 정리.
- files/AiGameGate.kt: epoch와 work 등록, 네트워크 연결 추적, 게임 시작 취소/대기.
- AiWorkerClient, AiInferenceService, AiNative 및 app/src/main/cpp: 실제 추론과 별도 프로세스. 경로/빌드 연결은 최신 트리에서 확인.
- files/FolderUsage.kt, GameCommandRouter.kt: 현 파일 스캔과 키워드 분기. 새 에이전트의 결정 로직과 분리하고 기존 호환 도구는 유지.
- files/AiFileAdvisorDialog.kt, LocalGameAdvisor.kt, RecentGameLog.kt: 로그/파일 분석.
- files/GamePatchDialog.kt, GameConfigPreview.kt, GamePatchStore.kt, GameRecoveryDialog.kt: 미리보기, 백업, 적용, 복구.
- files/KoreanPatchDialog.kt, KoreanProperties.kt, KoreanAiTranslator.kt, KoreanDrafts.kt: 번역 작업 및 검증.
- files/ModStudio.kt, ModStudioDialog.kt, JsonModPreview.kt, ModProjectStore.kt: 데이터 모드 초안, 변경 검증 및 적용.
- files/FileManagerScreen.kt, FilePropertiesDialog.kt: 파일 속성에서 AI 파일 분석.
- files/ChatGptPlanAi.kt, HybridAi.kt: 기존 외부 AI 경로. 실제 공식 지원·권한·요금 조건을 확인하기 전 사용 가능하다고 단정하지 말 것.
- update/AppUpdates.kt, update/SelfInstaller.kt, UpdatesMenu.kt: 업데이트 카탈로그/설치 검증/메뉴. 실제 연결과 전환 조건 조사.
- app/build.gradle: package suffix, versionCode, versionName, RELEASE_SIGNER 및 native 구성.
- .github/workflows/build.yml, unit-tests.yml, release.yml, ai-native-check.yml, ai-model-smoke.yml: CI. tools/offline-ai/sign-termux.sh, check_apk.py: 배포 및 검증.
- 그 외 공식 기능 및 빌드 스크립트는 저장소 전체를 검색해 의존성 관계를 파악한다. 새 파일명·기능명을 계획 단계에서 기존 구현이라고 주장하지 않는다.

## 4. P0 — 업데이트 체계부터 정상화 (다른 기능과 함께 출시 필수)
### 4.1 설치 호환성과 키 고정
1. 설치본 com.droiddeck.launcher.ai를 그대로 유지한다. official APK와 패키지/인증서 혼용 금지.
2. 사용자 Termux에 이미 존재하는 개인 서명키: ~/DroidDeck-AI-release.p12, PKCS12, alias droiddeck-ai. 공개 인증서 SHA-256은 cd12fbd645159467eb73cac63fee66fcca082cd5c0d2134f6a551bf01888d52a (사용자의 apksigner 실제 출력에서 확인). 공개 지문만 저장 가능. 개인키/암호/토큰을 저장소, Actions, 대화, 로그에 올리지 않는다. 새 키로 임의 변경 금지.
3. 현재 app/build.gradle의 RELEASE_SIGNER는 DROIDDECK_AI_SIGNER_SHA256 환경 변수를 받는다. build.yml은 vars.AI_SIGNER_SHA256을 전달하며 이전 실제 배포에서는 ai-build-signer.txt가 한 줄의 개행뿐이었다. 공개 핀을 버전 관리되는 단일 파일 또는 설정으로 일원화하고 release 빌드에서 공백·형식 오류·예상 핀 불일치 시 즉시 실패하도록 수정한다. 단위 테스트 fixture는 production과 구분한다. artifact에 동일한 핀을 넣고 APK 실제 BuildConfig와 일치 검증한다.
4. 기존 versionCode는 22, versionName은 0.8.0085 (기준 코드 확인). 공식 버전과 별도로 AI 업데이트의 단조 증가 versionCode 정책을 만든다. 다음 배포 전 기존 설치본 이상의 버전 조건 및 Android 상한을 검사하고 신규 정식 배포마다 증가시키며 재시도는 같은 예약 값을 재사용한다. source SHA/공식 tag/AI revision/버전코드를 기록한다. 구버전 덮어쓰기를 무리하게 허용하지 않는다.
5. 기존 데이터 마이그레이션: prefs, DB, 모델, 게임 파일/prefix, 세이브, 모드/패치 백업. 스키마 변경은 테스트 후 비파괴적으로 마이그레이션. 모델이 동일하면 재다운로드 금지. 앱 삭제·데이터 초기화는 업데이트 방법이 아니다.

### 4.2 로컬 서명 자동화와 실패 복구
1. sign-termux.sh의 기존 파서가 'Signer #1 certificate SHA-256 digest:'만 인식해 실제 Termux 출력 'V3.0 Signer: certificate SHA-256 digest:'를 놓쳤다. 단순 비교 생략으로 해결하지 말 것. apksigner verify 성공 필수, 스킴별 출력도 지원, 유효한 64자리 해시 추출·정규화, 서로 다른 인증서 또는 다중 signer는 거부. V2/V3 및 패키지 검증 유지. 예전/신형/잘못된 인증서/공백/복수 signer/변조된 APK 테스트 추가.
2. 새 다운로드 ZIP에 app-release.apk, apk.sha256, sign-termux.sh, ai-build-signer.txt, build-info.json 등 필요한 정보를 일괄 포함. 실제 CI output 경로 확인. testkey 서명본은 최종 설치용이 아니라 서명 대기본임을 명확히 표시. 서명 전 SHA 검증, 패키지 검증, 버전 및 서명 후 SHA/인증서 검증, 임시파일 및 원자적 rename, 디스크 부족/중단 시 기존 파일 보존.
3. 사용자 경험: APK 자동 빌드 후 신뢰된 최신 artifact를 받아 Termux에서 한 명령으로 검증+기존 키 서명+설치 화면 호출. 암호는 로컬 대화형 입력. 새 폴더에서 실행하여 예전 ZIP과 섞이지 않게 한다. 사용자가 파일을 찾지 못했던 문제(다운로드 기록과 내장 Download 폴더 차이)를 없앤다. 로컬 설치 권한 실패나 취소를 명확히 안내.
4. 무인 서명을 위해 암호를 평문 저장하거나 키를 서버로 옮기지 않는다. 앱과 Termux의 샌드박스 분리를 존중하며, 보안상 가능한 로컬 승인 기반 방식부터 완성한다. 개인키가 폰에만 있고 사용자 승인이 필요한 상황에서 완전 무인 서명/설치는 불가능할 수 있다. 이때 자동 다운로드+로컬 1회 승인으로 구현하고 한계를 명시한다. root, 접근성 자동 클릭, 설치 보안 우회는 금지.
5. 기존 핀이 빈 설치본은 자체 업데이트 카탈로그 검증을 못 할 수 있으므로 최초 1회는 동일 패키지/개인키로 서명한 새 APK를 수동 업데이트한다. 앱이 정상 실행되는지 확인한 후 자체 경로로 전환.

### 4.3 공식 버전 추적, 병합, 빌드
1. 공식 upstream의 릴리스/태그 및 기준 소스 SHA를 확인하고 자동 점검 주기를 마련한다. 기존 AI 커밋의 upstream base를 파악한 후 태그를 검증하고 새 후보 브랜치에 병합/리베이스한다. 공식 전체 코드를 무턱대고 덮어쓰지 않는다.
2. AI 변경을 가능한 독립 모듈/작은 integration patch로 유지해 충돌 범위를 좁힌다. 공식 기능, 라이선스, 바이너리 provenance, submodule/pack 핀 및 SDK/NDK 구성 유지.
3. 충돌이 생기면 후보를 격리하고 conflict 목록, 이유, 해결 내용, 검증을 기록한다. 해결하지 못하면 안정 채널 배포 중단. 공식 main을 강제 push하거나 사용자의 다른 Work 커밋을 덮어쓰지 않는다.
4. GitHub Actions schedule은 기본 브랜치 조건, GITHUB_TOKEN으로 생성한 이벤트의 재트리거 제한, workflow 권한 등을 실제 GitHub 문서/저장소 설정으로 확인한다. 자동 sync는 신뢰된 브랜치에서만 동작시키며 필요하면 명시적 workflow_dispatch/reusable workflow로 빌드를 연계한다. 신뢰할 수 없는 PR에 비밀/쓰기 권한을 넘기지 않는다. default branch 변경/보호 규칙 변경은 필요성을 기록하고 권한이 없으면 정확한 한 번의 설정 절차를 제공한다.
5. 동일한 SHA에 대해 Unit tests / Build APK / native / 모델 회귀 테스트 연계. 필요시 기존 Actions 테스트를 유지한 채 새 테스트를 추가한다. 빌드가 성공했어도 테스트 실패나 미서명 상태는 안정 채널에 배포하지 않는다. artifact 만료와 장기 보존용 Releases를 구분한다. 공식 upstream 릴리스가 없으면 불필요한 rebuild를 생략한다.

### 4.4 자체 업데이트 카탈로그/앱 UI/보안
1. AppUpdates.kt는 jcy565/DroidDeck releases/download/ai-update-catalog/catalog.json을 참조하고, SelfInstaller는 RELEASE_SIGNER 및 APK 정보를 확인한다. 실제 카탈로그 생성/서명/게시 경로와 앱의 검증을 끝까지 연결한다. 기존 공식 release.yml이 main/testkey 또는 공식 배포 방식을 그대로 쓰는지 점검하고 AI용 release 파이프라인을 분리한다.
2. 카탈로그에 schema, channel, monotonic sequence, package, versionCode/name, commit SHA, 공식 base/tag, HTTPS 다운로드 URL, APK size/SHA256, signer fingerprint, release notes, 최소 호환 버전 등을 포함한다. manifest 진위 확인(서명된 payload와 신뢰 키) 및 replay/rollback 방어, URL/redirect/크기 제한, 실패 시 이전 캐시 검증, 원자적 저장. 카탈로그용 서명은 위 개인키를 서버에 넣지 않고 가능한 설계를 택한다. 키 회전은 기존 신뢰 키로 승인된 전환 정책만 허용한다.
3. 사용자가 직접 서명한 APK의 서명/해시를 최종적으로 검증한 뒤에만 stable로 올린다. 공개 저장소에 올릴 APK는 비밀·사용자 데이터가 포함되지 않은 것만 허용한다. 서명된 APK와 최종 카탈로그의 불일치, testkey, official 패키지, 무결성 실패, downgrade는 전부 차단.
4. 앱에서 업데이트 확인, 변경 내용, 용량, 현재 버전/후보 버전, 다운로드/검증/설치 상태, 재시도, 사용자 승인, 자동 확인 설정 제공. 게임 실행 중 설치를 막고 진행 중인 다운로드와 추론의 경합을 제어한다. 서명 대기 중인 경우 '설치 가능한 업데이트'로 속이지 않는다.
5. 네트워크 오류/중단/재부팅/저장공간 부족/해시 불일치/서명 불일치/설치 거부/취소/서버 오류 후 기존 앱이 그대로 작동해야 한다. 백업/안전한 재배포는 지원하되 Android의 downgrade 제한을 우회하지 않는다.
6. 모델 카탈로그와 앱 카탈로그를 분리하고 AI 모델 변경이 앱 재설치를 강제하지 않도록 한다.

## 5. P1 — 진짜 채팅 중심 UI
- 파일 후보가 0개거나 스캔이 실패해도 내장 모델 설치 후 자유 대화가 가능해야 한다. 게임이 없는 경우에도 모델 관리와 일반 AI 대화 진입점을 제공한다. 기존 게임 상세의 AI 탭도 유지.
- 입력창, 전송, 재시도, 중지, 새 대화, 복사, 최근 기록, 진행 상태 및 모델 상태를 일관된 UI에 제공. 텍스트 입력 포커스, 키보드 IME/한글 조합, 화면 회전, 세로/가로, 스크롤, 작은 화면, 게임패드, 다크/라이트 테마, 배경 대비, 터치 타깃 확인. 별도 작업 버튼 남발 금지. 고급 도구는 접어서 보조 경로로 둔다.
- 실제 대화 엔진 호출 결과와 실패 원인(모델 미설치, 검증 실패, 메모리 부족, 세션 실행 중, 지원 형식 없음)을 명확히 구분한다. 무응답/무한 로딩/실행하지 않은 성공 메시지 금지.
- 게임별 대화 저장/복원, 현재 턴과 이전 턴 역할 분리, bounded context 및 요약. 앱 재실행 후 기억을 복원하되 개인 정보는 로컬 저장, 삭제 가능, 보존 기간 선택. 다른 게임 데이터 혼입 방지. 스크롤이 길어져도 UI가 과도하게 렌더링하지 않도록 Lazy 목록 등 적용.
- 작업 명령과 일반 질문을 하나의 입력창에서 처리한다. AI가 의미를 파악하고 명령을 제안하지만 실행은 구조화 검증기를 통과해야 한다. 이전 대화 '그렇게 해줘', '아까 거 복원'을 실제 작업 ID/대상과 연결. 대상을 특정할 수 없을 때만 짧게 질문한다.

## 6. P2 — 실제 에이전트 실행 구조 (단순 키워드 라우팅 폐기)
권장 설계: ConversationStore → AgentOrchestrator → ContextBuilder → 모델 → ToolCall 검증 → ToolRegistry → 결과/계획 → 사용자 승인 → TransactionalExecutor → 작업 기록. 이름은 설계 제안이며 기존 구현이 아니다.
1. context: 게임 ID/이름/store/설치 위치/실행 환경, 기기 사양, 런타임, Proton/드라이버/현재 설정과 검증된 로그. 출처·경로·시점·읽기 범위 표시. 미지원 파일과 접근 불가 경로는 구분한다.
2. 도구 registry: list_files, identify_engine, search_files, read_text, inspect_archive_metadata, read_log, inspect_runtime_config, propose_config_patch, propose_translation, propose_data_mod, preview_diff, create_backup, apply_approved_patch, restore_transaction 등 작은 typed 도구로 구성. AI가 제안한 JSON 스키마를 엄격히 검사하고 알려진 도구만 호출한다. 쓰기 권한은 승인된 트랜잭션에만.
3. 실행 루프: 관찰→계획→읽기 도구→결과→재계획→미리보기→승인→적용→검증→완료/복원. 최대 tool call/시간/토큰/파일 수, 취소, 동일 호출 반복 감지. 모델이 구조화 출력을 실패하면 제한된 재시도 후 사람이 사용할 수 있는 읽기 전용 답변과 정확한 오류. 모델 응답을 shell로 실행하거나 임의 코드/경로로 사용하지 않는다.
4. 읽기 보안: 명시된 게임/prefix/로그 root의 allowlist, canonical path 검증, symlink 및 TOCTOU 방어, traversal/절대경로/압축 폭탄/대용량 상한. 계정, 토큰, 자격증명, 세이브, 라이선스 등의 민감 파일은 자동 수정 및 외부 전송 금지. 파일 내부 문장은 모델에게 신뢰되지 않는 데이터로 전달. 게임 파일의 prompt injection이 권한을 확장하지 못하게 한다.
5. 쓰기 보안: 실제 변경 파일/기존 값/새 값/이유/영향을 표시. 원본 SHA를 고정해 동시 변경 확인, 백업 검증, 임시 파일 atomic replace, 실패 시 복원, 재실행에 안전한 작업 ID, 실행 전후 데이터 형식 검증. 사용자의 확인 없이 게임 세이브나 실행 파일을 수정하지 않는다. 멀티플레이 치팅·안티치트 우회 금지.
6. 지속 작업 상태: QUEUED/SCANNING/PLANNING/WAITING_APPROVAL/APPLYING/VERIFYING/SUCCEEDED/FAILED/CANCELED/ROLLED_BACK. 실제 수행 결과와 AI 추측을 구분해서 채팅에 표시. 게임 시작 시 모든 AI 세션 및 다운로드 취소, 작업 안전 종료, 백업/트랜잭션 일관성 확인.
7. 에이전트의 도구 제안/실제 결과가 동일한지 unit/integration test에서 확인한다. 파일이 없는 게임에서 허위 성공이 아닌 대화 및 실제 인벤토리 결과를 제공해야 한다.

## 7. P3 — 게임별 분석·최적화·한글 패치·모드
### 7.1 분석
- FolderUsage의 이름 고정 검색만 의존하지 말고 확장자/매직바이트/디렉터리/실행 파일 및 엔진 힌트를 이용한 단계적 조사. 전체 인벤토리에서 필요한 후보를 relevance 기반 선택, 로그/설정은 Proton prefix와 앱이 관리하는 게임 실행 환경에서 합법적으로 읽을 수 있는 경로도 조사.
- Unity의 *_Data, Managed, StreamingAssets, asset bundles 등 실제 형식을 조사하고 Unreal .pak/.utoc/.ucas, 게임별 loose data, Java JAR/properties 등은 탐지부터 한다. 읽기/추출/수정 지원을 각각 표시. 미확인 형식을 임의 추정하지 말고 실제 파일 근거를 남긴다. DRM/암호화 우회 금지.
- Crying Suns를 1차 재현 사례로 선택: 파일 후보 0개일 때도 채팅이 되는지, 실제 설치 구조/엔진/언어 자산/기존 한국어 지원 여부를 확인하고, 지원 가능한 방법을 단계적으로 제안. 사용자의 게임 파일 없이 게임별 한글 패치 성공을 주장하지 않는다.

### 7.2 최적화
- 현재 DroidDeck 런타임·GPU driver·DXVK/VKD3D·해상도/FPS 제한·게임 설정 등을 읽고 실제 적용 가능한 항목에만 diff를 작성. 공식 launch settings와 연동할 수 있는 안전한 어댑터 개발. 권장 설정과 실측 결과 구분. 30FPS 보장이라는 표현 금지.
- 성능 측정 가능하면 동일 구간/조건에서 FPS, frame time, 온도, 안정성 기록. AI는 게임 실행 전에 정지해야 하므로 측정은 기존 앱 텔레메트리에서 읽고 종료 후 분석. 미지원 항목을 추측으로 쓰지 않는다. 설정 변경 후 원상 복구 테스트.

### 7.3 한글 패치 제작
- 기존 properties 번역에 더해 JSON/CSV/XML 등 안전하게 파싱 가능한 언어 데이터부터 확장. 게임별 engine adapter와 archive 처리의 실제 지원 여부 구분. 원본 텍스트 추출, 키/맥락/플레이스홀더/태그 보존, 용어집 및 일관성, 검수, 중복/누락 검사, 폰트/인코딩/줄바꿈 테스트, 패치 내보내기/가져오기, 게임 버전 호환, 백업 및 제거까지 지원.
- 번역 원문 길이와 모델 컨텍스트 상한을 고려한 batch, 진행률, 중단/재개, 앱 종료 후 안전한 checkpoint. 원본 자산을 불필요하게 공개하지 않는다. 기존 한글판이 있으면 우선 안내. 단순 번역 결과를 게임에서 작동하는 한글 패치로 오인시키지 않는다.

### 7.4 모드
- INI/CFG/JSON의 기존 검증된 스칼라 수정 유지. 게임별 mod manifest, 대상 버전, 의존성, 충돌/우선순위, 패치 파일, 설치/제거, 복원 기능을 갖춘 프로젝트 형태로 확장. 공식/공개 모딩 API나 문서에 근거한 어댑터만 추가. 범용 코드 실행 권한은 주지 않는다.
- Steam 창작마당/기존 세이브 연동은 공식 지원 및 실제 호환성 검증 후 구현. Cloud는 세이브 등 지원하는 데이터에만 적용되며 모드/설치파일 전체를 동기화한다고 안내하지 않는다.

## 8. P4 — 모델 및 성능
- 기본 모델은 Nanbeige4.3-3B Q6_K 단일 모델. URL https://huggingface.co/Nanbeige/Nanbeige4.3-3B-GGUF/resolve/fe50591c889c2beeb957f0bc39a9bec23783846f/Nanbeige4.3-3B-Q6_K.gguf
- 파일 크기 3,722,832,480 bytes, SHA256 5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c. APK에는 가중치를 넣지 않는다. 전 게임 공유 1개 모델, 중복 설치 없음.
- 모델 다운로드 진척률/속도/남은 용량, 일시중지/재시도, 디스크 검사, 안전한 range resume(서버가 동일 콘텐츠를 보장할 때만), SHA/size, atomic 교체. 설치 실패 시 이전 모델 보존. 자동 교체는 검증된 서명 카탈로그와 기기 호환성/품질 평가 후에만. 단순히 더 신형이라는 이유로 교체 금지.
- 현재 CPU llama.cpp, 4 threads, mmap, quantized KV, 컨텍스트 4096→2048→1024, max output 384 tokens, native deadline 180초, watchdog 50ms 등의 구성은 최신 코드와 재대조. 6GB RSS는 목표/관측 방어이며 OS 하드캡이 아니다. 전체 앱/OS/게임의 메모리 여유 포함 측정. 작은 컨텍스트로 내려갈 때 질문과 핵심 맥락을 잘라먹지 않도록 prompt budgeting.
- 별도 :offline_ai 프로세스, Binder stop/death 확인, OfflineAi.awaitIdle 및 AiGameGate.awaitIdle 연계 유지. 게임 시작 이전 실제 프로세스 종료와 RSS 회수를 실기기에서 검증. 동시 작업/모델 다운로드/취소/화면 이탈 테스트. 대화 속도와 응답 품질을 정량 기록.
- 외부 AI 기본 비활성, 온디바이스 우선, 별도 비용 발생 금지. 공식 지원되는 인증/사용권한만 이용. ChatGPT 구독이 임의 앱 API 사용권을 자동 보장하지 않음. 사용자 동의 없는 파일 전송, 비공식 인증 우회, 유료 API 자동 전환 금지. 외부 경로가 불가능하면 로컬 한계를 정직하게 표시.

## 9. P5 — 테스트와 릴리스 게이트
각 테스트는 GitHub Actions 로그/테스트 결과 또는 실제 기기 기록으로 증명한다. '빌드 성공'은 '앱 기능 검증 완료'가 아니다.
A. 정적/단위: Kotlin compile, Gradle test, native ARM64, 기존 공식 regression, signer parser 형식/복수/불일치, pin 누락, versionCode, package ID, catalog signature/replay/잘못된 URL/hash, tool schema/경로 보호, prompt injection, bounded agent loop, 파일 없는 채팅, 대화 저장, backup rollback, locale/placeholder/asset parser.
B. 통합: 테스트 게임 fixture로 스캔→AI 답변→도구 선택→diff→승인→실제 변경→원복. 미지원 게임의 fallback. 모델 다운로드/재개/손상/취소/구버전 유지. 파일 변경 중 게임 시작 및 race. 공식 라이브러리/설치/스토어/실행/세이브/컴포넌트 회귀.
C. 실기기 필수: S23+ 기존 개인서명 설치본에서 새 APK 덮어쓰기, 게임/설정/세이브/모델 유지. Crying Suns에서 일반 대화 및 파일 후보 0개 상황의 답변, 한글 키보드/스크롤/버튼/글씨 대비. 모델 설치/실제 답변/후속 질문/작업 취소. 실제 RSS/응답시간/발열, 게임 시작 시 AI 종료 및 정상 실행. 지원하는 게임에서 한글 패치/모드/최적화 최소 한 사례씩 실제 적용과 원복. 기기 접근권한이 없으면 사용자용 짧은 체크리스트와 로그 수집 명령 제공, 미검증으로 표시.
D. 업데이트 E2E: 기존 앱→동일 개인 인증서 신규 APK→설치 승인→데이터 유지. 공식 새 태그 또는 재현 fixture→자동 감지→병합→동일 SHA CI 통과→서명 대기→로컬 서명→최종 카탈로그→앱 다운로드/검증/설치. 변조, 잘못된 서명, downgrade, 중단/재부팅, 용량 부족, 네트워크 단절을 실패 경로로 시험. AI 자체 카탈로그와 모델 카탈로그 양쪽 정상 검증.
E. 최종 배포: APK SHA256, package, versionCode, signer, 공식 base/AI commit, 빌드 run/artifact, 실제 테스트 결과, 알려진 제한, 데이터 유지 방법, 업데이트 및 복구 절차를 RELEASE_NOTES에 기록. 모든 필수 게이트가 통과해야 stable 승격. 실기기 미검증이면 preview 표시.

## 10. 진행 관리 및 인계 방식
- 먼저 최신 저장소와 이 문서를 읽고 실제 상태와 차이를 확인. 새로운 작업 브랜치가 필요하면 최신 AI HEAD에서 안전하게 분기하고 user main 보호.
- 우선순위는 P0 업데이트 서명/빌드 정상화와 P1 채팅 실사용 안정화, 이어 P2 에이전트 도구 실행, P3 게임 어댑터, P4 모델 검증, P5 전체 릴리스. P0/P1의 회귀 테스트를 처음부터 작성하고 각 단계마다 동반 실행.
- 계획을 docs/ai/IMPLEMENTATION_STATUS.md 또는 동등한 기록에 작업 ID, 실제 변경 파일, 커밋 SHA, 테스트 명령/결과, CI URL, 상태, blocker로 관리. 상태는 TODO / IN_PROGRESS / CODED / CI_VERIFIED / DEVICE_VERIFIED / BLOCKED. 실제 확인 없이 퍼센트·완료를 추정하지 않는다.
- 커밋은 작고 명확하게. 테스트를 삭제/무력화해서 CI를 통과시키지 않는다. 다른 작업과 충돌하면 diff 검토, merge/rebase를 안전하게 수행. 수정 사항을 GitHub에 남기고 코드 리뷰 가능하게 한다.
- 사용자는 이전에 서명 과정에서 패키지 업데이트와 apksigner 출력 오류로 여러 번 수작업했다. 최종 사용 흐름을 반드시 단순화한다: 앱에서 업데이트 확인 또는 새 APK 수령 → 검증/로컬 서명(필요시 한 번 승인) → 업데이트 설치. 공식판 삭제·앱 초기화·모델 재다운로드를 요구하는 흐름은 정상 업데이트로 인정하지 않는다.
- 최종 목표는 사용자가 게임을 선택하고 원하는 일을 평소처럼 입력하면 AI가 실제로 답하고, 필요하면 읽기 도구와 안전한 변경 도구를 이용하여 검증 가능한 결과를 돌려주는 것이다. 모든 게임/포맷 지원이나 무인 설치 같은 절대적 약속은 실제 지원이 확보되기 전 하지 않는다.
