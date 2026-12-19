# Night Ferry 실모델 한글 패치 시험

2026-12-19 KST · [시험 실행법](../../tools/offline-ai/korean-corpus/README.md) · [영한 대조표](../../app/src/test/resources/korean/ferry/lines.tsv) · [실모델 응답](../../tools/offline-ai/korean-corpus/recorded.json) · [판정 근거](../../tools/offline-ai/korean-corpus/labels.tsv)

## 시험 범위

- 기준은 `27fc57481ff1a6b9674db94ba096dd60da1710c5`다. 영문 안내판, 승선 대사, 등불 개수와 조작, 좌초·도착 양쪽 결말을 포함한 원작 게임이다. 영어 원문과 한국어 기준안을 먼저 고정하고 모델에는 영어 한 줄씩만 보냈다. 기준안과 아래 정성 판정은 Dot이 대조했다. 독립된 한국어 검수자의 확인은 남아 있다.
- 앱의 `AiModelCatalog.initial`에서 Nanbeige4.3-3B Q6_K, 리비전 `fe50591c889c2beeb957f0bc39a9bec23783846f`를 사용했다. 실행 전에 3,722,832,480바이트와 SHA-256 `5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c`를 확인했다. 로더의 GGUF file_type 15 표시는 Q4_K - Medium이다. 이 차이를 유지해 [앞선 시험](https://github.com/jcy565/DroidDeck/blob/e90f8e9e9705a1d99ab6dfd06ffdd64b056d7c65/docs/ai/DDKO_NANBEIGE.md)과 동일 파일을 사용했다.
- Debian x86_64에서 기존 앱 JNI 빌드(SHA-256 `6954727569596d09379181f8b8b376cfef1ae00cdaa537dc6f2d0d619b10a7bf`)를 재사용했다. 해당 시험 이후 [C++ 소스](../../app/src/main/cpp/offline-ai/offline_ai.cpp) 변경이 없고 호스트용 추출 코드가 바이트 단위로 일치함을 확인했다. llama.cpp `88405c1afe4557e6e90e078650d94d61a3a568aa`, CPU 4스레드, 호스트 할당 2코어, 컨텍스트 4096, K q8_0, V q5_1, Flash Attention, greedy 샘플러, 번역 모드 한 줄 응답을 사용했다.
- `한글 패치 만들어줘` 요청을 판별하고 `KoreanBuild.scan → draft → KoreanAiTranslator → OfflineAi.prompt → AiNative.generate`를 사용했다. Android 서비스와 파일 선택기, 기기 발열·성능은 측정하지 않았다. JNI에서 이미 첫 줄로 제한한 응답을 Kotlin trim 전에 보관했다. 각 프롬프트·응답 해시, 소요 시간과 JVM 포함 프로세스 최고 RSS를 기록했다. 패치 적용 단계의 기록 재생은 추론 수에 더하지 않았다.

## 앱 변경과 화면 검증

- [앱 변경 a8b4627](https://github.com/jcy565/DroidDeck/commit/a8b4627f154f7e8a84cf4b97bc5a18dfb3158c87)은 `Destination: Glass Harbor`의 응답이 `**번역 라인:**` 한 줄로 끝난 사례를 다룬다. 목적지 정보가 없지만 한글과 형식 검사를 통과했고 기존 영문 설명 경고도 없었다. 이 마크다운 제목만 남은 경우 **번역문 누락 확인**으로 이동해 원문과 비교할 수 있다. 공백과 전각 콜론을 허용한다. 원문 자체가 같은 제목인 경우, 일반 강조 문구와 제목 뒤에 내용이 이어지는 경우는 제외한다. 다른 제목이나 의미 오류는 놓칠 수 있다.
- 수동 교정 즉시 경고가 사라진다. 해당 문구도 그대로 저장·공유·설치할 수 있다. 단어·키 이름·영어를 바꾸지 않으며 기존 자리표시자와 형식 검사는 유지했다.
- 호스트 JUnit 47건, [GitHub 범위 확인](https://github.com/jcy565/DroidDeck/actions/runs/50418527766/job/155562672820), [한패 대상 42건](https://github.com/jcy565/DroidDeck/actions/runs/50418527819/job/155562674575)이 통과했다. [임시 보고서](https://github.com/jcy565/DroidDeck/actions/runs/50418527819/artifacts/17280567292). 별도 검증 브랜치 `dot-ddko-model-corpus-check`의 [6a8f2fc](https://github.com/jcy565/DroidDeck/commit/6a8f2fc54077d6ce431c086ff4ee9cf2da56e4a5)와 작업 브랜치의 app 트리는 `93f6cd19d64a10819c381907803ac4f95abfdab3`로 일치한다.
- [KoreanPatchFlowTest](../../app/src/test/java/com/droiddeck/launcher/files/KoreanPatchFlowTest.kt)는 Robolectric API 34에서 **한글 패치 · 제작·가져오기·복원**으로 진입했다. 첫 화면 3개가 저장된 시점의 실제 프로젝트를 가져와 경고 이동, 원출력 재내보내기 바이트 일치, 설치 가능 상태, `목적지: 유리항` 교정 뒤 경고 해제와 다른 두 줄 불변을 확인했다. 전체 기준안 12개는 3쪽 미리보기, 명시적 설치, 복원까지 대조했다. 문서 선택 결과만 테스트 URI로 대체했다. Android 실기기나 상용 게임은 사용하지 않았다.

## 원출력 평가

| 지표 | 실모델 첫 실행 | 한국어 기준안 |
|---|---:|---:|
| 시도 / 문서에 포함 | 12 / 11 | 12 / 12 |
| 응답 없음 | 1 | 해당 없음 |
| 형식·변수 검사 탈락 | 0 / 11 | 0 / 12 |
| 영문 부연 경고 | 0 / 11 | 0 / 12 |
| 번역 안내 제목 경고 | 1 / 11 | 0 / 12 |
| 기준안과 완전히 같은 문장 | 0 / 11 | 12 / 12 |

[원출력 검사표](fixtures/ferry/raw.tsv)와 [기준안 검사표](fixtures/ferry/reference.tsv)를 분리했다. 응답 11줄의 JNI 소요 시간 합계는 1,308,898ms, 관측 최고 RSS는 4,205,350,912바이트다. 용어집·기존 번역 재사용은 0줄이다. `{name}`, `{lit}/{total}`, `%s`, `%d`의 값과 순서를 유지했다. 형식 검사는 번역 의미의 정확성을 보장하지 않는다.

- 문맥 대조에서 11줄 중 9줄에 문제가 있었다. 의미 오류 4줄, 용어 1줄, 문법·표현 3줄, 내용 없이 제목만 있는 경우 1줄이다. 그중 새 경고가 1줄을 표시했고 나머지 8줄에는 두 경고가 모두 없었다. 예를 들어 `다시 불어라 (R)`는 키를 유지했지만 재출항을 설명하지 못했다. 반대로 `늦었구나, {name}.`과 `점등된 조명: {lit}/{total}`은 기준안과 달라도 의미를 유지했다.
- 영문 부연은 실제 응답에 양성 표본이 없었다. 오탐 0, 누락 0이며 재현율은 구할 수 없다. 새 제목 경고는 실제 1건을 잡았고 오탐·누락은 없었다. 한 사례에서 만든 규칙을 같은 사례로 확인한 결과라 일반화는 미검증이다.
- [별도 대조군 결과](fixtures/ferry/probes.tsv)는 영문 설명 적중 2, 오탐 2, 누락 1, 정상 통과 3이었다. 소문자 키 이름 `left mouse button`과 작품명 `Songs from the Sea`를 잘못 경고했고 짧은 설명 `Sail again!`을 놓쳤다. 이 대조군은 실제 신규 추론 수에 포함하지 않았다. 영문 판정 기준을 확대하거나 번역을 강제로 삭제하지 않았다.

## 중단된 호출

첫 실행에서 `Deck.choice`의 프롬프트를 기록하고 다음 행을 시작하기까지 180.15초가 걸렸다. C++ 제한은 180초다. 로그에 `graph_compute: ggml_backend_sched_graph_compute_async failed with error 1`, `llama_decode: failed to decode, ret = 2`가 남았다. 시간 제한과 일치하는 중단이며 JNI 응답이 없어 언어·형식 판정에서 제외했다. 게임은 해당 버튼의 원문을 유지했다.

첫 수집기의 모든 행 응답 확인은 실패했다. 앱은 11줄을 이미 프로젝트로 안전하게 저장했다. 그 파일을 그대로 보존하고 프롬프트만 있는 실패 행은 기록 파일에서 null로 구분하도록 수집기를 수정했다. 수정 후 기록 재생과 세 문서 검증이 성공했다. 앱의 실행 제한, 검사와 모델은 변경하지 않았다.

단독 재시도는 동일한 `locales/en.ini` 경로에 [Deck]의 choice 한 줄만 둔 새 게임 폴더로 수행했다. 같은 모델·JNI·설정으로 실행했고 프롬프트는 첫 호출과 바이트 단위로 같았다. 179,622ms, 최고 RSS 4,170,473,472바이트, 실제 응답은 `켜는 등불 (좌 마우스 버튼)`이다. 응답 SHA-256은 `f014226a89358b498d72044f840a1a788bf2ef50d0bde81cf7cf5886d676b3af`다. [한 줄 패치](../../tools/offline-ai/korean-corpus/retry.ddko)를 첫 프로젝트의 빈 항목에만 가져왔다. 재시도까지 모델 호출 13회, 응답 12개다.

[재시도 포함 12줄](fixtures/ferry/recovered.tsv)은 형식 오류 0개, 영문 부연 경고 0개, 제목 경고 1개다. 새 문장은 키 이름의 의미를 대략 옮겼으나 동작 지시와 표현이 어색해 검토 대상으로 분류했다. 기준안과 대조한 전체 품질 문제 10개 중 9개는 경고가 없다. [갑판 화면](fixtures/ferry/recovered-deck.png)에서 첫 실행에 남았던 영어 버튼이 한국어로 바뀌었다.

## 적용과 원복

| 모델 초안 | 한국어 기준안 |
|---|---|
| ![원출력 선착장](fixtures/ferry/raw-dock.png) | ![기준안 선착장](fixtures/ferry/reference-dock.png) |
| ![원출력 갑판](fixtures/ferry/raw-deck.png) | ![기준안 갑판](fixtures/ferry/reference-deck.png) |

[원본](fixtures/ferry/original.json) · [실모델 패치 적용 화면](fixtures/ferry/raw.json) · [재시도 포함 화면](fixtures/ferry/recovered.json) · [기준안 적용 화면](fixtures/ferry/reference.json)

선착장과 갑판, 좌초 후 재시도, 등불 1/2, 입항을 Chromium 480×720에서 키보드와 마우스로 진행했다. 환경에서 파일 URL 탐색을 차단해 게임이 현재 INI와 설정·세이브를 읽어 만든 HTML을 Playwright에 직접 전달했다. 실제 표시 문자열과 버튼, 화면 크기를 검사했다. 명시적 승인 전에는 원본을 확인하고, 문서별로 빈 프로젝트에 재가져온 뒤 SHA-256을 입력해 임시 게임에만 적용했다. 적용 후 `KoreanBuild.scan`이 적용본을 찾았고 복원 후 원문과 표시 기록이 다시 일치했다. UTF-8 BOM, CRLF, 주석·키·공백, 원본 429바이트, 세이브와 설정은 각각 바이트 단위로 대조했다. 추가 시험에서 잘못된 승인 해시는 백업 생성 전에 거부됐고, 응답 한 글자를 바꾼 기록은 재생 전에 거부됐다.

| 파일 | SHA-256 |
|---|---|
| [기록 파일](../../tools/offline-ai/korean-corpus/recorded.json) | `80030354754f3df8f105eb975c1f13a0572e5598c9fbc05bb9d450d097e127eb` |
| [실모델 11줄](fixtures/ferry/raw.ddko) | `c0fbcd2f407e63036d8e30e12ae6f30b03b4fdbb05b882a91e0ccefa39af9c17` |
| [재시도 포함 실모델 12줄](fixtures/ferry/recovered.ddko) | `9d1868e94d2c428442e578efc7e580aec05322ffba211a377516d7111ef94fc0` |
| [기준안 12줄](../../app/src/test/resources/korean/ferry/reference.ddko) | `3ee552912393be300187a91818855c0d6b6bc057290482fd2009005fca463d1b` |
| 원본·세 복원본 | `fe55e5b0420f93fc7c3d2ffe452c76edde53e7c4df2441fe087bd57abcac9348` |
| 실모델 적용 INI | `f3f9e8a34900980bc461a3d31bbe7b7b2ed2de2f063f97d96aa79a451ecd3e7d` |
| 재시도 포함 INI | `672e3e5a375608f5c0c2fa04e1519ea6d4231c5c2fe35cf301c07809926e82e4` |
| 기준안 적용 INI | `b57731e20e2718187f2759bc388c569e855030988eb4a25491fef23445b5979a` |
| saves/slot1 | `220ac42a9dd75c0aaa4f996419f42fcb12c2bc9d3a404c54f1ea7b2d3ea04802` |
| controls.cfg | `71aa818ac7c5103b3ead84bee96d4eda75baef7ce76b34d0e4eaa34b99842089` |
