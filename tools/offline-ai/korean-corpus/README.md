# Night Ferry 한글 패치 시험

[시험 결과와 한계](../../../docs/ai/DDKO_FERRY.md) · [12개 원문과 한국어 기준안](../../../app/src/test/resources/korean/ferry/lines.tsv)

밤 나룻배의 등불을 켜서 유리항에 들어가는 작은 게임이다. 그림과 대사, 게임 코드는 이 시험을 위해 만들었다. 저장소 [라이선스](../../../LICENSE)에 따라 게임과 언어 표를 재배포할 수 있다. 상용 게임 파일, 폰트, 모델 가중치는 포함하지 않는다. 한국어 기준안은 모델 출력과 분리해 추론 전에 작성했다. 독립된 사람의 검수는 아직 받지 않았다.

## 게임 실행

저장소 루트에서 비어 있는 임시 작업 위치를 만든다. Python 3.10 이상이 필요하다.

```sh
work=$(mktemp -d)
python3 -B tools/offline-ai/korean-corpus/game.py "$work/night-ferry"
```

표시된 `play.html`을 브라우저에서 연다. Enter로 승선하고 Tab으로 등불 색을 바꾼다. 빨간색일 때 등불을 켜면 좌초한다. R로 다시 시작한다. 청록색일 때 등불을 두 번 켜면 동전 7개를 얻는다. 한 번 켜면 빨간색으로 돌아온다. 키보드 대신 화면 버튼으로도 진행할 수 있다. 패치를 적용하거나 복원한 뒤 같은 명령으로 HTML을 다시 생성한다. 이 실행기는 지정한 폴더의 `play.html`을 갱신하므로 시험 전용 폴더를 사용한다.

## 패치 시험 실행

Linux x86_64, UTF-8 환경에서 JDK 21, Kotlin 2.1.0, Python 3.12.14, Playwright 1.62.0, Chromium 156과 Noto Sans CJK KR을 사용했다. `KOTLIN_HOME/lib`에 컴파일러, 표준 라이브러리와 kotlinx-coroutines-core-jvm이 필요하다. Chromium은 PATH 또는 Playwright의 설치 경로에서 찾는다. 시험은 매번 새 임시 폴더를 만들며 사용자 게임을 입력으로 받지 않는다.

```sh
runner=tools/offline-ai/korean-corpus/run.py
python3 -B "$runner" replay "$work"
python3 -B "$runner" reference "$work"
```

- `replay`는 [기록 파일](recorded.json)의 JNI 응답을 읽는다. 원문 파일, 앱에서 다시 만든 프롬프트, 응답과 내보낸 문서의 SHA-256을 확인한다. [첫 화면 초안](../../../app/src/test/resources/korean/ferry/dock.ddko)과의 바이트 일치도 확인한다. 별도 재시도에서 저장된 [한 줄](retry.ddko)을 원출력 프로젝트의 빈 항목에 가져와 12줄을 다시 검증한다. 모델을 실행하지 않는다.
- `reference`는 기준안 12줄만 시험한다. [기준 패치](../../../app/src/test/resources/korean/ferry/reference.ddko)와 같은 바이트를 생성해야 한다.
- 준비된 패치마다 검토표를 읽고 표시된 `APPLY raw <SHA-256>` · `APPLY recovered <SHA-256>` 또는 `APPLY reference <SHA-256>` 한 줄을 입력한다. 입력이나 파일이 다르면 적용하지 않는다. 대상은 새 시험 게임뿐이다.
- Playwright가 외부 통신 없이 게임이 로드한 HTML을 메모리에서 렌더링한다. 승선, 좌초, 재시도, 등불 1/2, 도착 경로에서 본문·버튼·변수 치환과 화면 크기를 검사한다. 매 단계의 PNG와 `screens.json`, 검토 TSV, 패치, 백업이 결과 폴더에 남는다. 복원 후 출력과 원본 바이트, 설정과 세이브도 비교한다.
- `score.py`는 저장된 원출력에 대한 [판정표](labels.tsv)의 주석을 이용한다. 형식 검사, 초안으로 수락한 행의 검토 경고, 문구 일치와 의미 판정을 구분한다. [영문 경고 대조군](probes.tsv)은 이전 실모델 한 줄과 별도로 작성한 7줄이다. 새 추론 표본 수에 합산하지 않는다.

## 고정 모델로 다시 생성

`JAVA_HOME`을 JNI 헤더가 있는 JDK로 지정한다. CMake 3.22 이상, C++17과 [앱 CMake](../../../app/src/main/cpp/offline-ai/CMakeLists.txt)의 GIT_TAG에 고정된 깨끗한 llama.cpp 체크아웃이 필요하다. [앱 카탈로그](../../../app/src/main/java/com/droiddeck/launcher/files/AiModelCatalog.kt)의 모델을 로컬 경로로 제공한다. 모델 다운로드, 외부 AI, 유료 키는 사용하지 않는다.

```sh
python3 -B "$runner" infer "$work" --model /path/to/model.gguf --llama /path/to/llama.cpp
```

`run.py`는 앱 소스에서 호스트용 선언과 프롬프트 조립부, 패치 가져오기 코드를 추출한다. 추출 지점이 바뀌면 검토가 필요하다. `Collect.kt`가 모델 크기와 해시를 확인하고 `KoreanBuild.scan → draft → KoreanAiTranslator → OfflineAi.prompt → AiNative.generate`를 실행한다. 앱의 한 줄 추론 인터페이스에서 받은 바이트를 trim 전에 보존한다. 호출마다 측정한 시간과 JVM을 포함한 프로세스 최고 RSS를 기록한다. 사용 가능한 결과만 `.ddko`로 내보낸다. 재사용이나 시도하지 않은 행이 있으면 중단한다. 호출했지만 응답을 받지 못한 항목은 null로 기록하고 설치 시 원문을 남긴다.

새 추론 결과는 전용 폴더에만 남는다. 새 결과에 과거 의미 판정표를 자동으로 적용하지 않는다. 새 출력을 확인한 후 각 행의 주석과 경고 적중·누락을 별도로 검토한다.
