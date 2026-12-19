# 한글 패치 검토와 복원 시험

## 게임 상세 → AI

테스트 게임을 설치한 두 폴더에 같은 `locales/en.ini`를 두었다. 파일은 UTF-8 BOM과 CRLF를 사용한다. 두 번째 폴더의 세이브는 언어 파일과 같은 이름을 사용한다. 스캔이 세이브를 언어 표로 잘못 선택하는 경우도 검사한다.

| 항목 | 원문 | 검토한 번역 |
| --- | --- | --- |
| Menu.play | Start game | 게임 시작 |
| Menu.hello | Hello, {name}! | 안녕하세요, {name}! |

1. 첫 폴더의 AI 탭에서 “한글 패치 만들어줘”를 전송한다. 한 개의 호환 파일과 내장 용어집만으로 두 초안을 만든다.
2. **설치 미리보기**에서 원문과 번역을 확인하고 **패치 내보내기**로 `translation.ddko`를 저장한다. 첫 폴더의 언어 파일은 그대로 둔다.
3. 초안이 없는 두 번째 폴더에서 **한글 패치 · 제작·가져오기·복원 → 패치 가져오기**로 두 줄을 읽는다. 미리보기 전에는 설치 버튼이 없어야 한다.
4. **설치 미리보기**로 두 문장을 확인한다. 아직 원본과 세이브가 그대로인지 검사하고 **백업 후 설치**를 누른다. 변경된 INI 전체를 기대한 바이트와 대조한다.
5. 창을 닫고 AI 탭에서 같은 버튼으로 다시 검색한다. 완전히 번역된 파일이 복원 화면으로 연결되어야 한다. **패치 제거 · 원본 복원**을 누르고 원본과 세이브를 바이트 단위로 대조한다.

[KoreanPatchFlowTest](../../app/src/test/java/com/droiddeck/launcher/files/KoreanPatchFlowTest.kt)는 프로덕션 GameAiPanel과 KoreanPatchDialog를 사용한다. 시스템 문서 선택 결과만 임시 파일 URI로 대체했다. [KoreanBuildTest](../../app/src/test/java/com/droiddeck/launcher/files/KoreanBuildTest.kt)는 다른 게임 폴더, 외부 변경, 복원 뒤 재검색도 검사한다.

```sh
./gradlew testReleaseUnitTest --tests '*Korean*Test' --tests '*LanguageTableTest' -PskipRust=true -PunitTestsOnly=true
```

## Linux에서 테스트 게임 실행

Debian 13, OpenJDK 21, Kotlin 2.1.0, Python 3.12.14에서 같은 INI를 읽는 숫자 맞히기 게임을 별도로 실행했다. 테스트용 진입 코드가 앱 소스의 KoreanDrafts, KoreanProperties, LanguageTable, GamePatchStore를 호출했다. 원본, 적용, 복원 단계마다 게임 프로세스를 새로 띄우고 읽기 전용 세이브에서 목표 숫자 7을 불러왔다. 5와 7을 입력해 매번 두 번째 시도에 성공했다. 이 시험의 세이브와 화면 시험의 바이너리 세이브는 서로 다른 테스트 자료다.

| 단계 | 언어 파일 크기 | 첫 두 줄 | 언어 파일 SHA-256 |
| --- | ---: | --- | --- |
| 원본 | 69 B | Start game / Hello, Jin! | `4475dab5c8605d0251e96ef473c9de436805948ef92a13aca975483076f564f2` |
| 적용 | 82 B | 게임 시작 / 안녕하세요, Jin! | `4e425f717ddcec5daeb38634464545808802d38071d3e946e66ca2b7fd8899c1` |
| 복원 | 69 B | Start game / Hello, Jin! | `4475dab5c8605d0251e96ef473c9de436805948ef92a13aca975483076f564f2` |

- `translation.ddko`는 223 B이며 SHA-256은 `8dacfca04598ab51f17ce0588b9350d20c9a81a0a83e53513d5da581e0e5995b`였다.
- 세 단계 모두 세이브 SHA-256은 `10159baf262b43a92d95db59dae1f72c645127301661e0a3ce4e38b295a97c58`였다. 원본과 복원본은 별도로 `cmp`도 통과했다.
- 호스트 JUnit 4.13.2에서 LanguageTableTest와 KoreanDraftsTest 11건이 통과했다.

실제 Android 설치, 시스템 문서 제공자, ARM64 모델 추론, 상용 게임의 한글 폰트와 렌더링은 확인하지 않았다. 다음 실기기 시험에서는 동일한 두 줄로 위 순서를 실행하고, 적용 뒤와 복원 뒤에 각각 게임을 열어 메뉴와 이름 치환을 확인한다. 게임을 종료한 상태에서만 설치와 복원을 진행한다.
