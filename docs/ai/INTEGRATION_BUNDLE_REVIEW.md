# 통합 후보 74e7444 검토

게임 상세 대화에서 GameAgent가 propose_translation으로 선택한 번들은 ContentStudio의 자동 탐색 목록에 없을 수 있다. 이전 코드는 이 경우 EnginePack.read로 직접 열고 승인 시에도 목록에 포함된 번들만 UnityBundle.checkLayout으로 확인했다. 새로 탐지되는 MainMenu 표도 이 경로에서 편집할 수 있었다.

합성 UnityFS의 MainMenu 표를 검토한 다음 StreamingAssets/catalog.json을 생성했다. 수정 전 자동 탐색은 거부했지만 수동 경로의 ContentTransactions.install은 예외 없이 파일을 교체했다. 수정 후 실제 UnityFS 헤더를 기준으로 수동 열기, 설치 준비, 파일 교체 직전의 무결성 검사를 수행한다. 자동 탐색의 경로와 인덱스 제한은 유지한다. 복원은 저장된 해시와 백업 검증을 그대로 적용한다.

## 검증

- UnityChatIntegrityTest는 모의 도구 응답으로 GameAgent.run에서 합성 번들을 선택하고 초안을 만든 뒤, 카탈로그 추가 시 열기와 설치 거부 및 원본 유지를 검사한다. 다른 확장자의 UnityFS와 .sig 검사, 정상 설치 후 서명 파일이 생겨도 원본으로 복원되는 경우도 포함한다.
- JVM 21, Kotlin 2.1.20, JUnit 4.13.2에서 46건 통과. 대화 10건, 그래픽 13건, Unity 23건을 한 번에 컴파일하고 실행했다. 실제 GameAgent, PackedLanguage, 그래픽 파일 처리와 공통 ContentTransactions를 사용했다.
- 임시 호스트 하네스에서 Android 전용 저장·로그·세션 및 미사용 도구를 대체했다. 모델 응답은 고정했고 파일과 프로필은 합성했다. Android 전용 그래픽 조정기 2건과 Unity 도구 안내 1건은 제외했다.
- 그래픽 추천·적용 시 프로필 재확인, 검토 후 승인, 복원 충돌 검사와 대화 실패·재시도 처리는 소스 검토를 병행했다. 추가 변경은 하지 않았다.
- Compose 화면, 실제 모델과 게임, 기기 GPU·FPS, 실제 Android 실행 설정 저장은 미검증이다. 진행 중인 Android 통합 검사에는 이 후속 커밋이 포함되지 않는다.

안드로이드 통합 시 UnityChatIntegrityTest, UnityBundleTest, UnityHanpaTest, GeneralAiChatFlowTest, UniversalGraphicsFlowTest를 함께 확인한다.
