# Unity 내장 다국어 표 탐색 검증

기준 Preview 69 10946ddf, 체크리스트 e2eef7f5의 D01–D05 및 G01·G02·G06 부분 검사.

## 재현

UnityHanpaTest.unityLocaleHeaderIdentifiesNeutralTextAssetWithoutLanguageFilename은 언어 파일이 없는 게임 폴더에 합성 SerializedFile을 만들고 한패 탐색 진입점 KoreanBuild.scan을 호출한다.
TextAsset 이름은 MainMenu이며 확장자가 없다. Key, Id, English(en), 영어 주석, Japanese(ja), Korean(ko) 열이 있다.
수정 전 UnityHanpaTest 일부와 UnityCsvTest 17건 중 이 검사만 실패했다. Game_Data/resources.assets를 기대했으나 목록이 비어 있었다.

## 변경 및 경계

기존 이름 검사에서 탈락한 경우에만 독립 SerializedFile 또는 UnityFS 직렬화 플래그가 있는 항목의 TextAsset을 검사한다.
기존 Unity CSV 파서가 영어·한국어 열, 행 폭, 고유 키와 ID를 검증하고 번역할 빈 한국어 셀이 있어야 한다.
일반 CSV, 알 수 없는 바이너리, 다른 형식과 게임별 설정의 탐색 범위는 그대로다.
기존 승인과 백업 경로를 재사용한다.

## 시험 범위

호스트 JVM 21, Kotlin 2.1.20, JUnit 4.13.2에서 21건 통과.
UnityHanpaTest 중 Android 도구 안내 의존 검사 mixedScanRequiresMatchingLayoutAndNeverTreatsOversizeAssetsAsText를 제외하고 UnityCsvTest와 UnityBundleTest를 함께 실행했다.
임시 호스트 하네스는 Robolectric 실행기를 제거하고 Android 진단·도구 안내 및 미사용 AI 도구 선택을 대체했다.
안전 경로 검사와 UTF-8 디코더는 원본에서 추출했고 번역 응답은 고정했다.
실제 파서, 초안 생성, 재조립, 설치·복원 코드를 실행했다.

- 독립 .assets 및 UnityFS .bundle에서 모델 입력은 빈 한국어 칸에 해당하는 영어 한 행뿐이다.
- 원문·다른 언어·기존 한국어·주석·키·ID·변수·BOM·CRLF와 주변 바이너리 보존을 바이트로 비교했다.
- 검토 전후 원본 유지, 오래된 계획 거부, 적용 후 원본 복원, 저장 파일 유지, 중복 열·ID와 미등록 항목 제외를 검사했다.

Android 통합 재검사 명령은 다음과 같다.

    ./gradlew -PskipRust=true :app:testDebugUnitTest --tests '*UnityHanpaTest' --tests '*UnityCsvTest' --tests '*UnityBundleTest'

실제 모델 품질, Android 화면 조작, 실게임의 한국어 표시·폰트 및 실기 복원은 미확인이다.
