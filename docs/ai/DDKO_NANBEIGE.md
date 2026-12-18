# Nanbeige 실모델 한글 패치 검증

2026-12-18 KST · Linux 호스트 · [재현 절차](../../tools/offline-ai/korean-e2e/README.md) · [시험 코드 4027511](https://github.com/jcy565/DroidDeck/commit/40275114500b2d18a86e9484404e1d6738829e3b)

실모델이 두 문장을 생성했고 용어집·번역 메모리 재사용은 0건이었다. 기술 검사를 통과한 두 문장 중 한 문장에 오역과 영문 설명이 남았다. 모델 원출력과 검토자가 한 줄을 수정한 결과를 각각 게임에 적용한 뒤 복원했다. 아래 두 파일은 이 시험용 숫자 맞히기 게임의 `locales/en.ini` 전용이다.

| 원문 | [실모델 원출력](fixtures/nanbeige/guess.ddko) | [검토 후 패치](fixtures/nanbeige/guess-reviewed.ddko) |
| --- | --- | --- |
| Welcome back, {name}! | 환영합니다, {name}! | 환영합니다, {name}! |
| You found the hidden number! | 다음을 발견했습니다! (Hidden number found!) | 숨겨진 숫자를 찾았습니다! |

첫 문장은 ‘다시’의 뉘앙스가 약하지만 이름 변수를 보존해 그대로 두었다. 두 번째 문장은 모델이 목적어를 잘못 번역했고 영어를 덧붙였다. 검토자가 바꾼 문장은 실모델의 생성 결과로 집계하지 않는다.

## 실행과 검증

- 개발 기준은 `0dcd6646772adf32549d1a11b445bbf22756791d`, 앱 Git 트리는 `8ea39691aa2194fcbcbba23e2821a390fdbd3bff`이다. Debian 13 x86_64에서 OpenJDK 21, Kotlin 2.1.0, CMake 3.31.10, Python 3.12.14를 사용했다.
- [AiModelCatalog.initial](../../app/src/main/java/com/droiddeck/launcher/files/AiModelCatalog.kt)의 Nanbeige4.3-3B Q6_K, 모델 리비전 `fe50591c889c2beeb957f0bc39a9bec23783846f`를 사용했다. 3,722,832,480바이트와 SHA-256 `5d89fb9600b8ffa82a5291f13b5f1f7f6a3ff38d1c6158668621fbbff4bfca1c`를 대조했다. 짧은 입력과 같은 크기의 잘못된 입력은 테스트 게임을 만들기 전에 각각 거부했다.
- GGUF의 `general.file_type=15`는 고정 llama.cpp에서 `Q4_K - Medium`으로 표시됐다. 로더가 읽은 201개 텐서는 q6_K 132개, q8_0 24개, f32 45개다. 이 불일치를 기록하며 카탈로그의 파일과 해시는 변경하지 않았다.
- [앱 C++](../../app/src/main/cpp/offline-ai/offline_ai.cpp)와 [llama.cpp 88405c1](https://github.com/ggml-org/llama.cpp/commit/88405c1afe4557e6e90e078650d94d61a3a568aa)을 JNI 공유 라이브러리로 빌드했다. [실행기](../../tools/offline-ai/korean-e2e/run.py)가 Android 의존 파일에서 AiNative, [OfflineAi.prompt 및 템플릿 조립부](../../app/src/main/java/com/droiddeck/launcher/files/OfflineAi.kt), 가져오기 병합 코드 등을 골라 호스트용 Kotlin으로 컴파일한다. Kotlin 소스의 추출 위치가 바뀌면 실행기도 재검토한다.
- `KoreanBuild.scan → draft → KoreanAiTranslator.translate → OfflineAi.prompt(translation=true) → AiNative.generate`로 실행했다. `DROIDDECK_TRANSLATION_LINE`과 빈 think 블록을 확인했다. CPU 4스레드, 컨텍스트 4096, K q8_0, V q5_1, greedy 샘플러를 사용했다. 외부 AI 호출은 없다.
- 두 JNI 호출은 각각 78,492ms와 140,288ms가 걸렸다. JVM을 포함한 프로세스의 최고 RSS는 각각 4,174,176,256바이트와 4,182,884,352바이트였다. 이 호스트는 CPU 쿼터가 2코어다. 기기 성능을 예측하는 수치로 사용하지 않는다.
- [시험 코드](../../tools/offline-ai/korean-e2e/KoreanModelCheck.kt)가 원문 해시와 번역값을 확인하고 `.ddko`를 빈 프로젝트로 다시 읽었다. 이름 변수 누락과 INI 주석 삽입은 각각 거부됐다. UTF-8 BOM, CRLF, 주석, 키와 공백이 그대로인지 예상 파일 전체와 대조했다. 승인 전 게임 파일은 변경되지 않았다.
- 시험용 문서 SHA-256을 확인하고 `APPLY`와 해시를 입력해 원출력을 적용했다. 별도 호스트 검토 단계에서는 `Game.win`만 수정하고 파일 형식과 원문 해시를 다시 검사했다. 교정 파일을 재가져온 뒤 `APPLY REVIEWED`를 입력해 적용했다. 두 단계 모두 `GamePatchStore.apply`와 `restore`를 사용했다.
- JUnit 4.13.2 호스트 시험 43건이 통과했다. 대상은 KoreanPropertiesTest, KoreanAiTranslatorTest, KoreanDraftsTest, OfflineAiPromptTest, LanguageTableTest, GamePatchTest다.

## 실제 게임 출력

[테스트 게임](../../tools/offline-ai/korean-e2e/game.py)은 실행할 때마다 INI와 세이브에서 이름 Jin과 정답 7을 읽었다. 매번 5와 7을 차례로 입력했다. 화살표는 첫 추측보다 정답이 크다는 뜻이다.

| 단계 | 인사 | 힌트 | 승리 |
| --- | --- | --- | --- |
| 원본 | Welcome back, Jin! | ↑ | You found the hidden number! |
| 원출력 적용 | 환영합니다, Jin! | ↑ | 다음을 발견했습니다! (Hidden number found!) |
| 첫 복원 | Welcome back, Jin! | ↑ | You found the hidden number! |
| 검토본 적용 | 환영합니다, Jin! | ↑ | 숨겨진 숫자를 찾았습니다! |
| 두 번째 복원 | Welcome back, Jin! | ↑ | You found the hidden number! |

| 파일 | 바이트 | SHA-256 |
| --- | ---: | --- |
| 원본과 두 복원본 | 98 | `ccf3efa0dcb8faf4da34b222c6befff76154c05b800e94b9ee809a1a09b09030` |
| 모델 원출력 적용 INI | 125 | `6e464d54e960d3ca44eeeda780557dcaa4cb886be1f1710ad15122710b0abd59` |
| 검토본 적용 INI | 109 | `4d66dfab902fc5d28a96708bceef81c473b7dbc9c85315d7fbd14f753c50dcf7` |
| 세이브 전 단계 | 6 | `ee023e7aa82ad25fce0e2403c5bb75bfd787a87550a43ba0e4f8305e4af3893c` |
| guess.ddko | 261 | `5d35fa9193453c392fce76de156d460e14b601c6731dee5a72ffe42b972c2866` |
| guess-reviewed.ddko | 245 | `14068879d7b7c4502eedfb667ddcc85f7219a9ed7600b917f778103b61725559` |

두 복원본과 원본은 `cmp`로도 일치했다. 재실행 출력도 원본과 동일했다. 원출력 시험은 그대로 재현할 수 있으며 교정 단계는 별도 수동 검토 기록이다.

## 남은 확인

Android 설치·Binder·시스템 문서 선택기·기기 내 모델 실행·상용 게임의 폰트와 표시는 확인하지 않았다. 다음 작업 후보는 자리표시자를 통과해도 영문 부연이 남은 번역을 검토 화면에 표시하는 것이다. 고유명사나 게임 용어를 일괄 삭제하지 않도록 검토자가 결정하는 방식을 권장한다.
