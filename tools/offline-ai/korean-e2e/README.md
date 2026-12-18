# 실모델 한글 패치 회귀 시험

Linux 호스트에서 사용자 게임과 분리된 숫자 맞히기 게임을 새로 만들어 검증한다. 모델을 받거나 유료 API를 호출하는 작업은 포함하지 않는다. Android 설치, Binder, 기기 파일 선택기, 폰트 렌더링은 별도 시험이다.

## 준비

- Linux x86_64, CMake 3.22 이상, C++17, JDK 17 이상, Kotlin 2.1.0, Python 3.10 이상을 사용한다. `JAVA_HOME`은 JNI 헤더가 있는 JDK, `KOTLIN_HOME`은 `lib/`에 컴파일러와 표준 라이브러리, kotlinx-coroutines-core-jvm이 포함된 Kotlin 배포판을 가리킨다.
- [앱 카탈로그](../../../app/src/main/java/com/droiddeck/launcher/files/AiModelCatalog.kt)의 `initial`에 고정된 Nanbeige4.3-3B Q6_K GGUF 파일과 [CMake](../../../app/src/main/cpp/offline-ai/CMakeLists.txt)의 `GIT_TAG`로 체크아웃한 깨끗한 llama.cpp 저장소를 준비한다. 실행기는 로컬 소스를 사용하며 모델의 크기와 SHA-256이 카탈로그와 다르면 추론 전에 중단한다.
- 세 번째 인수는 빌드 전용 폴더다. 테스트 게임은 매번 그 아래 새로운 `game-check-*` 폴더에 생성된다. 실제 게임 경로를 입력하는 옵션은 없다.

```sh
python3 tools/offline-ai/korean-e2e/run.py /path/to/model.gguf /path/to/llama.cpp /path/to/test-work
```

화면에 출력된 두 번역과 이름 자리표시자를 확인한다. 승인하려면 출력된 `APPLY`와 문서 SHA-256을 그대로 입력한다. 승인 입력이 다르거나 문서가 바뀌면 중단한다. 성공 시 적용 후와 복원 후에 각각 게임을 새로 실행한다.

## 무엇을 검증하는가

1. `run.py`가 앱 CMake로 JNI 라이브러리를 빌드한다. Android 의존성이 있는 파일에서는 필요한 Kotlin 선언과 원래 프롬프트 조립·가져오기 코드를 골라 임시 `HostBindings.kt`로 컴파일한다. 추출 지점이 변경되면 시험 코드를 검토해야 한다. 나머지 한패 코드는 저장소 파일을 직접 컴파일한다.
2. `KoreanBuild.scan`과 `draft`가 두 줄의 영어 INI를 처리한다. `OfflineAi.prompt`의 번역 모드와 Nanbeige 템플릿으로 `AiNative.generate`를 호출한다. 각 원문에 대해 실모델이 응답하고 재사용 건수가 0이어야 한다. 번역을 미리 지정하거나 실패 시 다른 모델로 바꾸지 않는다.
3. 검토를 통과한 행만 `guess.ddko`로 내보낸 뒤 빈 프로젝트로 가져온다. 모델 응답과 재가져온 번역, 원문 해시를 대조한다. 변수 누락과 INI 주석 삽입을 거부해야 하며 BOM·CRLF·공백·키가 유지되어야 한다.
4. 승인 후 `GamePatchStore`로 백업·적용하고 재검색으로 적용본을 찾는다. 게임은 매번 세이브에서 이름과 정답을 읽고 5, 7 순서로 입력을 받는다. 세 단계의 출력과 세이브를 검사하며 복원 후 원본 바이트를 대조한다.

결과 폴더에는 프롬프트, `guess.ddko`, 단계별 INI와 출력, 복원된 게임, 테스트 백업이 남는다. 호스트 프로세스에서 관측한 RSS에는 JVM도 포함된다.
