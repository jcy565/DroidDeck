# ChatGPT 인증 코드 교환 진단

기준 Preview 69 10946ddf, 체크리스트 6628ed44 C01–C05 부분 확인.

## 실제 제보에서 확인되는 범위

DD-GPT-LOGIN-TOKEN-NETWORK는 브라우저에서 앱의 루프백 수신기로 응답이 돌아와 state와 클라이언트 검사에 통과한 뒤 TOKEN 단계에서 IOException을 받았다는 기록이다. 이 단계는 인증 코드 교환과 토큰 필드 처리에 쓰인다. 표시만으로 DNS, TLS, 서버 장애, 연결 중단, 계정 권한 중 하나를 원인으로 확정할 수 없다. 내장 모델 검증 및 RAM 제한과 별개다.

## 변경한 동작

인증 코드 교환의 진단 ID는 DD-GPT-LOGIN-TOKEN 뒤에 고정된 원인과 실패 지점 또는 HTTP 상태를 붙인다. OPEN은 HTTP 출력 스트림을 얻기까지, SEND는 쓰기 및 닫기, STATUS는 응답 상태 확인, BODY는 응답 본문 읽기 및 해석이다. HTTP 구현의 버퍼링이 있으므로 이 표식으로 서버가 실제 코드를 소비했는지 판단하지 않는다.

| 예시 | 의미 |
| --- | --- |
| DNS-OPEN | 이름 해석 실패 |
| TLS-OPEN | 보안 연결 또는 인증서 검증 오류 |
| CONNECT-OPEN | 연결 또는 경로 오류 |
| TIMEOUT-STATUS | 상태 확인 중 시간 초과 |
| INTERRUPTED-BODY | 본문 수신 중 소켓 또는 스트림 중단 |
| RESPONSE-BODY | 본문 형식 오류 |
| REDIRECT-302 | 리디렉션 차단 |
| INVALID_GRANT-400 | 기존 일회용 코드를 버리고 사용자가 새 인증을 시작해야 함 |
| NETWORK-STATUS | 위에서 분류되지 않은 입출력 오류 |

진단에는 서버의 원문, 예외 메시지, URL, 계정 식별자, 토큰 및 인증 코드를 넣지 않는다. 확인 요청 시 고정 진단 ID만 사용한다. 실패 후 인증 코드를 앱에서 자동 재전송하지 않는다.

유효한 신원만 승인되고 offline_access와 구독 권한이 없는 경우 로그인과 구독 권한을 분리한다. 계정·워크스페이스 정책상 구독 사용이 불가능한 경우 자동 반복이나 결제 전환을 하지 않는다. 응답 시험은 사용자가 크레딧 사용 중지와 전송에 동의한 뒤 직접 시작한다. 문자열 출력과 완료 이벤트가 모두 필요하다.

## 공식 문서 대조

- [등록과 로그인](https://developers.openai.com/siwc/token-sharing-open-source/sign-in)에서 루프백 주소, state, nonce, S256, 발급된 클라이언트 ID, 교환 시 동일한 리디렉션 URI와 리소스를 확인했다.
- [계정과 세션](https://developers.openai.com/siwc/token-sharing-open-source/profiles-and-sessions)에서 갱신과 해제 절차를 대조하고 사용량 링크를 [ChatGPT 사용량](https://chatgpt.com/settings/usage)으로 맞췄다.
- [오류와 복구](https://developers.openai.com/siwc/token-sharing-open-source/errors-and-recovery)와 [모델과 추론](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference)에서 권한 누락, 정책 제한 및 응답 완료 조건을 확인했다.

## 독립 검증

수정 전 UnknownHostException이 TOKEN-NETWORK로 합쳐지는 회귀 검사를 재현했다. 변경 후 JVM 21, Kotlin 2.1.20, JUnit 4.13.2에서 23건 통과했다. ChatGptTokenFlowTest 7건, 기존 ChatGptConnectionPanelTest 비화면 검사 4건, HybridAiTest 12건이다.

실제 ChatGptPlanAi와 AiGameGate 코드를 컴파일했다. 임시 호스트 하네스는 Android Context·Uri·시계·저장소·세션과 Robolectric 실행 환경을 대체했고 가상 HttpURLConnection, 합성 콜백과 스트림만 사용했다. 외부 로그인·API 요청·사용자 데이터 전송은 수행하지 않았다. 실제 브라우저와 수신 소켓, TLS 경로, 키스토어, 실제 서명 검증과 토큰 발급·갱신, 사용자 계정의 구독 권한과 실제 추론, Android 화면 및 실기 연결 복구는 미확인이다.

Android 검사용 명령은 다음과 같다.

    ./gradlew -PskipRust=true :app:testDebugUnitTest --tests '*ChatGptTokenFlowTest' --tests '*ChatGptConnectionPanelTest' --tests '*HybridAiTest'
