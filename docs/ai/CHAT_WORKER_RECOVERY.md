# 일반 및 게임 상세 대화 실패 복구

Preview 69 10946ddf 기준. 체크리스트 b62273ea B01–B04 부분 검증.

## 확인한 결함

게임 상세에서 후보 파일이 없으면 GameAgent.run이 읽기 전용 답변을 요청한다. 이때 도구 JSON을 반환하면 이전 코드는 실패 문구를 담은 정상 Result를 만들었다. GameAiPanel은 이를 성공으로 기록하고, 전송 시작 때 이미 지운 질문을 복구하지 않았다. 또한 모델 준비 상태가 false이면 구체적인 워커 종료 원인이 NO_MODEL로 대체됐다.

수정 전 호스트에서 새 GameChatRecoveryTest와 GeneralAiChatTest 7건 중 failedReadOnlyReplyNeverBecomesASuccessfulTurnOrToolRequest가 실패했다. 빈 입력 응답에 ModelFailure가 발생하지 않았다. 실제 OfflineAi는 빈 응답과 외부 요청 표시를 이미 거부하므로 안드로이드 경로에서는 특히 도구 JSON과 코드 블록이 문제다.

## 변경 및 확인

- 도구 호출이 허용되지 않는 답변에는 일반 대화와 같은 출력 검사를 사용한다. 정상 게임 도구 제안은 별도 검토 경로를 유지한다.
- 게임 대화는 추론 성공 뒤 질문을 기록하고 입력을 지운다. 실패·취소 때는 질문을 남긴다. 사용자가 전송 버튼을 다시 눌러야 재시도한다. 이전 실패와 도구 상태는 다음 질문의 문맥에서 제외한다.
- 두 화면에서 구체적인 원인과 복사할 오류 코드를 공유한다. WORKER_LOW_MEMORY를 주입한 시험에서 DD-CHAT-REPLY-WORKER_LOW_MEMORY가 유지됐다. 실제 메모리 부족을 재현하거나 메모리 소비를 낮춘 결과는 아니다.
- 다운로드와 기기 검증, 4 GB 상한, 게임 실행 게이트, 로컬 추론 및 파일 변경 승인 조건은 그대로다.

## 검증 범위

JVM 21, Kotlin 2.1.20, JUnit 4.13.2에서 GeneralAiChatTest와 GameChatRecoveryTest 총 10건 통과. 실제 GameAgent 및 GeneralAiChat과 AppEventLog의 분류·코드 생성 부분을 컴파일했다. 임시 호스트 하네스는 Android 저장·로그 연동과 사용하지 않는 아카이브·모드·로그 도구를 제외하거나 대체했다. 모델 응답, 취소와 워커 종료는 모의 입력이다. 작업 환경에 핀 GGUF와 Android SDK가 없어 실제 추론·워커 종료·UI는 미검증이다.

통합 검사용 명령은 다음과 같다.

    ./gradlew -PskipRust=true :app:testDebugUnitTest --tests '*GeneralAiChatTest' --tests '*GameChatRecoveryTest' --tests '*GeneralAiChatFlowTest' --tests '*GameAgentTest'

GeneralAiChatFlowTest에 게임 상세 입력 → 전송 → 메모리 부족 → 세션 중 전송 차단 → 직접 재전송 → 답변 및 중복 질문 확인 경로를 추가했다. Android 기기에서는 검증된 모델로 일반 및 게임 상세 대화 각각의 정상 응답과 중지·실패 후 복구를 추가 확인해야 한다.
