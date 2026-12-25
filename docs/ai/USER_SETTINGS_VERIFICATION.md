# 범용 그래픽 후보 탐색 회귀 검사

기준 10946ddf, 인계 문서 31443ece. F02·F03·F07 부분 검증.

기존 파일명 필터는 확장자를 제외한 user만 비교해서 user.settings를 누락했다.
등록 ID로 검증한 Proton prefix 내 Documents 하위 폴더의 해당 이름만 추가했다.
그래픽 섹션에서 이미 알려진 토글의 true/false만 허용한다. 숫자 범위, 파일의 실제 활성 여부는 추정하지 않는다.

호스트 JVM 21, Kotlin 2.1.20, JUnit 4.13.2, org.json 20240303에서 GraphicsInventoryTest 중 Android 실행 설정에 의존하지 않는 10건 통과.
임시 하네스에서 Robolectric 어노테이션 및 Android 연동 2건을 제외하고 SessionState는 유휴 상태로 대체했다.
GameAgent.safe와 KoreanProperties.digest는 원본에서 추출했다. 실제 탐색, 목표별 후보 생성, 모의 모델 응답 검증, 파일 쓰기와 복원 코드를 실행했다.
합성 user.settings에서 BOM과 CRLF 보존, 잘못된 ID 복원 차단, 저장 폴더 제외, 원본 바이트 일치를 확인했다. 기존 SJSON 회귀도 포함한다.

Android SDK가 없어 UniversalGraphicsFlowTest에 추가한 추천 버튼 → 검토 → 적용 → 복원 검사는 미실행.
실제 내장 모델 선택, 실제 게임의 파일 소비, Hades II 및 다른 엔진의 휴대폰 검증, GPU 렌더러 확인과 동일 장면 전후 측정은 남아 있다. F01–F10 완료 판정 없음.
