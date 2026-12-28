# DroidDeck AI 개발 체크리스트 — 요구사항 기준
기준일: 2026-12-24 KST · 기존 WORK_HANDOFF_V3.md의 진행 기록을 대체하지 않는 **실행용 미완료 목록**.
최상위 목표: 공식 DroidDeck 기능을 유지하는, 실제 게임을 분석하고 작업을 수행하는 AI 게임 도우미. 사용자가 자연어 또는 핵심 버튼으로 요청하면 AI가 필요한 도구를 선택한다.

## 운영 규칙 (항상 적용)
- 이 목록을 모든 작업 시작·인계 전에 읽는다. P0 → P1 → P2 순서, 사용자가 겪는 실기 실패 우선. 새 요청은 기존 항목에 연결하거나 ID가 있는 항목을 추가한다. 관련 없는 세부 프로필을 늘리지 않는다.
- 코드 작성 / 호스트·모의 테스트 / Android CI / 설치 가능한 APK / 실제 기기·게임 동작은 서로 다른 상태다. 필수 완료 증거가 없으면 [ ] 그대로 둔다. 작업 중이라는 이유로 삭제하지 않는다.
- 해당 항목의 완료 조건을 충족하면 **미완료 목록에서 삭제**하고 하단 완료 증거 대장에 ID, 버전/커밋, 검사 링크, 실기 확인 여부와 날짜를 남긴다. 버전이 바뀌거나 회귀하면 같은 ID를 미완료 목록에 다시 추가한다. 초안/모의 테스트/버전 번호는 완료 증거가 아니다.
- 사용자에게 기능 완료를 주장하기 전 실제 사용 흐름을 확인한다. 실제 게임/기기 검증이 불가능하면 명시하고 보류한다. 원본 기능, 계정, 게임 데이터, 저장 파일, 설치 모델과 개인 서명키를 보호한다.
- 기존 공식 main/안정 릴리스 보호. 유료 API, 추가 결제·크레딧 사용·별도 서버 금지. 실시간 번역은 범위 밖이다(요청된 선택적 외부 번역 도구 설치 기능과 구별). 민감 정보, 토큰, 원문 파일은 로그·공개 저장소에 남기지 않는다. 외부 전송은 기능별 별도 명시적 동의.
- Codex는 큰 구현·통합, Dot은 가능한 작은 수정에 사용. 종료·한도·권한 문제를 정확히 기록하고 다음에 이어서 한다. 불필요한 승인 요구, 반복 체크·중간 보고, 작업 분산 금지. 검증을 생략하거나 약화하지 않는다.

## 현재 체크포인트 (사실, 완료 아님)
- 2026-12-29 05:34 KST AI142 정식 배포: 한패 제작·개별 검토에서 저장 모델 실제 무결성 확인 진행률 표시, 늦은·비정상 이벤트 차단. Android 8,721 통과/1스킵/실패 0, 실제 APK 전송·서명 검사 성공. 기기 번역·한패 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52379812252).
- 2026-12-29 04:33 KST AI141 정식 배포: 저장된 모델 재검증 과정에서 내장 AI 대화 시험이 즉시 실패하던 단계 처리 오류 수정, 실제 SHA 진행 회귀 검사. Android 8,720 통과/1스킵/실패 0, JNI·호스트 Q4/Q6·실물 APK 전송·서명 검증 성공. 일반 대화 및 Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52369399215).
- 2026-12-29 03:16 KST AI140 정식 배포: 모델 설치·전환 시 기존 파일 SHA 확인과 실제 다운로드 상태 분리, 올바른 파일만 100% 및 다운로드 전환 시 이전 진행률 초기화. Android 8,719 통과/1스킵/실패 0, 호스트 재시험·실물 APK 전송·서명 검증 성공. Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52355917148).
- 2026-12-29 02:19 KST AI139 정식 배포: 그래픽 실측 중간 RAM·발열 표본과 범위 표시, 시작/종료가 같더라도 중간 급변 시 비교 보류. Android 8,717 통과/1스킵/실패 0, 기존 DNS 호스트 재시험 및 실제 APK 전송·서명 검증 성공. Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52345841820).
- 2026-12-29 01:19 KST AI138 정식 배포: 모델 무결성 확인 후 실제 RAM 재측정 및 대화 컨텍스트 선택, 메모리 부족 시 안전하게 중단. Android 8,716 통과/1스킵/실패 0, 실물 APK 전송·서명 검증. Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52334848249).
- 2026-12-29 00:31 KST AI137 정식 배포: 저장된 모델 무결성 확인 실제 진행률·백그라운드 알림, 단계 전환·중지 시 오래된 콜백 차단. Android 8,715 통과/1스킵/실패 0, 실제 APK 전송·서명 검증. Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52326039483).
- 2026-12-28 23:38 KST AI136 정식 배포: 추론 전 실제 모델 SHA 읽기 진행률 및 취소 확인, 캐시·손상 검증 유지. Android 8,714 통과/1스킵/실패 0, 실제 Q4/Q6 호스트 및 APK 다운로드·서명 검증. Galaxy 실기 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52316626770).
- 2026-12-28 22:46 KST AI135 정식 배포: 30초 FPS 표본 시작·종료 RAM/발열 차이 표시, 비교 부적합 시 실행간 FPS 비교 보류. Android 8,713 통과/1스킵/실패 0, APK 다운로드·서명 검증. 실기 동일 장면 비교 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52307601355).
- 2026-12-28 22:00 KST AI134 정식 배포: 발열 중 그래픽 추천 보수화 및 화질 보존, Android 8,712 통과/1스킵/실패 0, 실제 APK 다운로드·서명 검사 성공. 기기 실측 FPS는 미확인. [최종 검사](https://github.com/jcy565/DroidDeck/actions/runs/52299774499).
- 2026-12-28 21:17 KST AI133 정식 배포: DX12 어댑터/기능 수준 오류의 실제 로그 신호 및 종료 전 원인 근거 보존, 일반 Proton 비교 안내. Android 8,711 pass/1skip/0fail, APK 다운로드 및 서명 검증. 실제 AI133 기기 검사 별도. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52293065816).
- 2026-12-28 20:35 KST AI132 정식 배포: NPU 선택/실시간 NPU·GPU 작동·대기·꺼짐·미확인 분리. Android 8,709 pass/1skip/0fail, 실제 APK 전송·서명 확인. 실제 Galaxy 실행 및 DX12 호환 미확인. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52286460500).
- 2026-12-28 19:52 KST AI131 정식 배포: NPU 선택 시 자동 이동하기 전 Proton 정확히 기록, NPU 비활성화 후 명시 승인 복귀, 새 수동 선택/누락된 항목/변경된 기본값 보호, 기존 Bionic 사용자는 선택 경고·게임 프로필 경로 제공. 실제 Android 8,708 pass/1skip/0fail, APK 다운로드 및 서명 검증 성공. 실기 DX12 호환·실제 NPU 동작은 미완료. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52279615088).

- **2026-12-28 19:10 KST · AI130 공개:** 0.9.0 code130, f969ad4ba740266dc87879728a96000c0debce35. D04/G05 개별 한패의 원문·최신 수정·용어 보호, 외부 경로 전송 전에 현재 원문 확인. Android 8,704 통과·1 스킵·실패 0, JNI·Q4/Q6 호스트·실제 APK 전송·서명 검증. [APK](https://nightly.link/jcy565/DroidDeck/suites/141332057786/artifacts/18038149484), Galaxy 실기 미검증.

- **2026-12-28 18:20 KST · AI129 공개:** 0.9.0 code129, 6783dda12277219e1db274a1a0a56bc09e7baba5. D04/G05 검증된 한패 일괄 용어 재사용·이름 누락 거부·원본 보존, 개별 번역 후속 변경은 검증 재발로 보류. Android 8,700 통과/1 스킵/0 실패, 실제 호스트 Q4/Q6·JNI·생산 전송·익명 ZIP·서명 검증. [APK](https://nightly.link/jcy565/DroidDeck/suites/141310201506/artifacts/18037736475), Galaxy 실기 미검증.

- **2026-12-28 16:29 KST · AI128 공개 배포:** 0.9.0 code128, 1d2f925189cd7069bc18d8a2a9e85ee91acac325. F04 기기 자원별 균형 추천 목표와 허용값·AI 보완안 검증 일치, 기존 720p/품질2 고정 중간값 차단 해결. Android 8,698 통과/1 스킵/0 실패, JNI·호스트 Q4/Q6 모델, 실제 생산/익명 다운로드·서명 통과. [APK](https://nightly.link/jcy565/DroidDeck/suites/141266704571/artifacts/18031580061). 실기 설치/기능/실측 FPS 미검증, 관련 항목 유지.

- **2026-12-28 15:36 KST · AI127 공개 배포 검증:** 0.9.0 code127, 3ed7d120a2986da23e4379c6727fa838c2dda62c. F01/F03/F04 품질축 개별 평가·전체 프리셋 충돌 보류·정확한 원본 해상도 비율·실행해상도 충돌 방지. Android 8,697 통과/1 스킵/0 실패, JNI·실제 호스트 Q4/Q6 대화 및 검증 성공, 생산 다운로드/익명 ZIP/실제 서명 확인. [APK](https://nightly.link/jcy565/DroidDeck/suites/141247961802/artifacts/18027752325). 실제 Galaxy 게임·FPS·설치·한패·채팅 등 실기 확인은 별도, 해당 항목 유지.

- **2026-12-28 14:35 KST · 0.9.0 AI 126 공개:** 한패 검토 최대10개 오프라인 초안 제작 foreground 서비스(화면 닫기/재진입/알림 취소/현재 행 저장 후 중단) 및 원문·최신 저장본 보호와 실제 진행 로그. Android 8,694 통과·1 스킵·0 실패, 실제 Q4/Q6 host·APK 전송/서명 검증. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52229963478), [APK](https://github.com/jcy565/DroidDeck/actions/runs/52232545261). 실제 Galaxy 화면꺼짐/다른 앱/한글 표시 미확인. B08/D04 유지.

- **2026-12-28 13:31 KST · 0.9.0 AI 125 공개:** 한패 가져오기·내보내기·미리보기·설치 시 원문/최신 저장 초안 충돌 검출 및 기존 수정본 보존. 실제 Android 8,690 통과·1 스킵·0 실패, 동일 소스 Epic 호스트 검사 1회 재검증 통과. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52220672026), [APK 전송·서명](https://github.com/jcy565/DroidDeck/actions/runs/52224621958), Galaxy 실기 미확인.

- **2026-12-28 12:17 KST · 0.9.0 AI 124 공개:** 한패 검토 중 원본 바뀌면 이전 정상 번역 유지하며 중단하고, 저장 직전 재확인. 한패/채팅/모델 백그라운드 상태 UI 처리 Main 보강. 실제 단위 8,687 통과·1 스킵·0 실패, 실제 호스트 모델 Q4/Q6, APK ARM64 v2/v3·직접/익명 전송 검증. [정식 검사](https://github.com/jcy565/DroidDeck/actions/runs/52213056663), [최종 전송](https://github.com/jcy565/DroidDeck/actions/runs/52215523947). S23+ 실제 실행·한패/채팅 성공 미확인, 항목 완료 처리 금지.

- 2026-12-28 09:17 KST: 공개 0.9.0 AI build123, Android 8,685 통과/1 스킵/0 실패. 개별 한패 번역의 메모리 할당 실패 시 기존 초안 보존·명시 재시도 및 추론 전후 원문 변경 확인. 실제 Q4/Q6 호스트·APK 전송·서명 검사 통과. Galaxy 실기 미확인.

- 2026-12-28 08:39 KST: 공개 0.9.0 AI build122, Android 8,683 통과/1 스킵/0 실패. XUnity 기록 손상·충돌·중단 설치 구분 및 불명확 상태에서 신규 설치/로더/온라인 버튼 차단, 안전한 상태 다시 확인. 기존 Steam 호스트 정리 오류 재검사 성공, 실제 APK 전송·서명 검증, Galaxy 실기 미확인.

- 2026-12-28 07:45 KST: 공개 0.9.0 AI build121, Android 8,681 통과/1 스킵/0 실패. 한패 직접 검토 화면의 실시간 내장 AI 입력·출력 진행 기록/복사, 각 호출 독립 계수·지연 콜백 차단 및 원본 보존 검사. 실제 Q4/Q6 host·APK 전송·서명 검증, Galaxy 실기 미확인.

- 2026-12-28 06:32 KST: 공개 0.9.0 AI build120, Android 8,680 통과/1 스킵/0 실패. 자동 백그라운드 한패의 실제 모델 입력·출력 카운터 및 행별 초기화, 저장 행과 구분, 실제 Q4/Q6 모델·APK 전송·서명 검사 통과. Galaxy 실기 미확인.

- 2026-12-28 05:54 KST: 공개 0.9.0 AI build119, Android 8,679 통과/1 스킵/0 실패. 모델 검증 실제 진행 기반 제한, 유휴/최대시간/메모리 안전 경계 유지, Q4/Q6 실제 모델 및 합성 시간 테스트, 실제 APK 전송·서명 확인. Galaxy 미확인.

- 2026-12-28 04:53 KST: 공개 0.9.0 AI build118, Android 8,678 통과/1 스킵/0 실패. 모델 검증 세 단계 실제 입력·출력 카운터 및 다음 단계 진행률 초기화, native JNI export 및 Q4/Q6 host 검사, 실제 APK 전송·서명 검증. Galaxy 실기 미확인.

- 2026-12-28 03:52 KST: 공개 0.9.0 AI build117, Android 8,677 통과/1 스킵/0 실패 (동일 SHA 재검사). 내장 AI 실제 대화 시험 백그라운드 서비스·추론 단계/카운터·중단 및 메모리 오류 진단, 기존 모델·대화 보존. 실제 APK 직접/익명 전송·서명 검증, Galaxy 실기 미확인.

- 2026-12-28 03:05 KST: 공개 0.9.0 AI build116, Android 8,674 통과/1 스킵/0 실패. 한패 검토 화면 및 직접 제작의 메모리·워커 실패 시 반복 추론 방지, 초안 유지와 미번역 항목 재개 검사. 실제 APK 직접/익명 전송·서명 검증, Galaxy 미확인.

- 2026-12-28 02:24 KST: 공개 0.9.0 AI build115, Android 8,672 통과/1 스킵/0 실패 (동일 SHA 재검사). 모델 임시 저장 경로의 비정상 파일·링크 차단 및 다운로드 재개 원본 보호. 실제 APK 직접/익명 전송·서명 확인, Galaxy 실기 미검증.

- 2026-12-28 01:31 KST: 공개 0.9.0 AI build114, Android 8,671 통과/1 스킵/0 실패. XUnity 설치·복구 기록 충돌 및 비정상 파일 오류 처리; 원본 보존. 실제 APK 직접/익명 전송·서명 검증, Galaxy 실제 기능 미확인.

- 2026-12-28 00:46 KST: 공개 0.9.0 AI build113, Android 8,670 통과/1 스킵/0 실패. 한패 AI 메모리·워커 실패 정확한 원인 보존 및 기존 초안 이어하기 검사. 실제 APK 직접/익명 전송·서명 검증, Galaxy 실제 기능 미확인.

- 2026-12-28 00:02 KST: 공개 0.9.0 AI build112, Android 8,669 통과/1 스킵/0 실패. 그래픽 AI 단계 로컬 메모리 부족 시 이미 계산한 안전 추천 보존 및 원인 기록. 직접/익명 APK 전송·서명 검증, Galaxy 실제 기능 미확인.

- 2026-12-27 23:19 KST: 공개 0.9.0 AI build111, Android 8,668 통과/1 스킵/0 실패. 모델 재시작 다운로드 시 임시 파일 용량을 반영하고 실제 공간 재검사. 실물 APK 전송·서명 검증 완료, Galaxy 실제 기능 미확인.

- 2026-12-27 22:39 KST: 공개 0.9.0 AI build110, Android 8,667 통과/1 스킵/0 실패 (단축키 테스트 환경 재검사). 게임 해상도 전체 가로·세로 일치 시에만 고정 16:9 실행 해상도 추천, 혼합 비율·불완전 설정 시 보존. 실제 APK 전송·서명 검증, Galaxy 실제 기능 미확인.

- 2026-12-27 21:46 KST: 공개 0.9.0 AI build109, Android 8,666 통과/1 스킵/0 실패. 대화 메모리 실패 코드와 질문 보존, 일반 중단을 게임 시작과 구분. 실제 APK 직접/익명 전송·서명 검증; Galaxy 실제 기능 미확인.

- 2026-12-27 21:04 KST: 공개 0.9.0 AI build108, Android 8,664 통과/1 스킵/0 실패. 한패 모델·작업자 실패 시 기존 초안 보존 후 정확한 원인 표시; 개별 출력 실패와 구분. 실물 APK 직접/익명 전송 및 서명 검증 완료, Galaxy 실제 기능 미확인.

- 2026-12-27 20:20 KST: 공개 0.9.0 AI build107, Android 8,663 통과/1 스킵/0 실패. 모델 미준비 상태에서도 기존 한패 초안 재검토, 변경된 원문만 제외하며 신규 초안 동작 보존. 실물 APK 전송·서명 확인, Galaxy 실제 설치·번역·FPS·대화 미확인.

- 2026-12-27 19:19 KST: 공개 0.9.0 AI build106. Android 8,662 통과/1 스킵, 실제 APK 직접·익명 전송·서명 검증. 정확한 언어 파일 쌍과 키·플레이스홀더 검사로 한패 누락 오판 방지; 실제 Galaxy 한패/FPS/대화 미확인.

- 2026-12-27 18:17 KST: 공개 0.9.0 AI build105, Android 8,659 통과/1 스킵. 전체 발견 그래픽 필드 평가 + 안전한 일부 AI 보완 및 실패 시 빠른 결과 보존. 실제 APK 전송·서명 검증, Galaxy FPS·적용 미확인.

- 2026-12-27 17:15 KST: 공개 0.9.0 AI build104, 채팅 기록 비활성화 중 응답 일시 보존·기록 차단 회귀 포함. Android 8,657 통과/1 스킵, 최종 실제 전송·서명·ARM64 검증 완료. 실제 Galaxy 기능은 미확인.

- 2026-12-27 16:39 KST: 공개 0.9.0 AI 103, e5f0ae1a..., 8656 pass/1 skip/0 failures, APK 직접·익명 전송, 서명 검증 완료. 같은 한패 제작 작업에서 검증·저장된 용어 재사용, 실패 용어 미전파. 실기 번역·FPS·대화 확인 남음.

- 2026-12-27 15:32 KST: 공개 0.9.0 AI 102, d75a94a4..., 8654 pass/1 skip/0 failures, APK 직접·익명 전송 및 서명 검증 완료. XUnity 로더 원인 13개·부분 설치 로그를 추가; 실기 번역/최적화/채팅 미검증. 체크리스트 유지.

- 2026-12-27 14:52 KST: 공개 0.9.0 AI 101, canonical b23c74175..., 8652 통과/1 스킵/0 실패, APK 직접·익명 전송 및 서명 검증 완료. 32개 읽기 전용 세부 그래픽 필드 추가 관찰, 실제 적용·기기 FPS·채팅·한패는 미검증. 기능 완료 항목을 임의 제거하지 않음.

- 2026-12-27 13:13 KST: **AI 100 공개 완료**, source f66262ffa8b6b8f7d7de7f18de84d0fc25ddafe3, 8650 Android pass/1 skip/0 failures, model/native pass, [최종 APK 검사](https://github.com/jcy565/DroidDeck/actions/runs/52055140252) and [ZIP](https://nightly.link/jcy565/DroidDeck/suites/140727240313/artifacts/17954195707). 저메모리 자체 캐시 정리 및 동일 세션 Android 종료 근거; 실기 99 RUN 비정상 종료 확인, 100 실제 설치/게임 안정성 미확인. 별도 사용자 요청 Lite v1 설정 ZIP 제공. Codex 사용 제한, 정확한 리셋 시점 미확인.

- 2026-12-27 12:33 KST: 0.9.0 AI **99 공개 완료**, source 54873a4c594a9c3a910522a1cf2788cac40173f6; Android 8640 pass/1 skip/0 failures, native/model passed, exact CI signer and full direct/anonymous verification [52051072272](https://github.com/jcy565/DroidDeck/actions/runs/52051072272). [APK ZIP](https://nightly.link/jcy565/DroidDeck/suites/140716659362/artifacts/17952018156). 백업 오류 추천 차단 분리·대화 진입·Proton 복구·RUN 실측 비교 및 recipe cache 포함. 사용자 98 실제 장치 설치/위쳐 실행 확인, 반복 비정상 종료 원인 미확정. 99 실기 설치·기능 미확인; 별도 메모리 세션 안전성 Codex 진행. 모든 실기 완료 조건 유지.

- 2026-12-27 11:25 KST: 공식 0.9.0 AI build98 공개 검증 완료 (8623 pass, 1 skip, 시험 APK ZIP/개인서명 대기 상태·실제 CI 서명·직접/익명 전송 검증, [APK](https://nightly.link/jcy565/DroidDeck/suites/140692697149/artifacts/17949286786)). 실기 설치·채팅·번역·FPS 미확인. Kai 소형 판별 실물 호스트 실험 분류 12/18 및 설정 추천 6/12, 앱 통합 제외. P0 chat clean d81a90a... (Codex 36 host pass 보고), actual isolated Android [52044071247](https://github.com/jcy565/DroidDeck/actions/runs/52044071247) 진행 중.

- 2026-12-27 10:54 KST: 공식0.9.0 통합 Android **8623 pass/1 skip/0 failures**, 421 host pass. 97 별도 공개 생략, AI code98 최종 canonical SHA 99139ab11156c946bc1af6dc1d7181515db47b3e build 52040909699 + unit/native/model/XR exact 진행. 공개 96 불변, 실제 APK 검증/기기 설치/기능 미완료.

- 2026-12-27 10:35 KST: Kotlin daemon 6GiB 적용 후 0.9.0 본 앱 compileReleaseKotlin 성공. 통합 SelfInstallerTest의 copy() fixture 컴파일 오류를 실제 Apk 생성자로 변경 (production 불변). clean ef08ddeb42c3329efd14b32a85e65cd34c014526, isolated 52038756408 재검사. 정식 96 유지, 97 단독 배포 금지.

- 2026-12-27 10:26 KST: 통합 52036609675 Kotlin backend GC overhead OOM (compiler heap 4GiB), XML 미생성. clean 16946c3c5b0c0606fd3baf81f196d10edf760d4d Kotlin daemon 6GiB build-host 설정만 추가, isolated 52037971351 재검사 중. 앱/실기 및 배포 미완료, 기존 96 유지.

- 2026-12-27 10:14 KST: 사용자 97 단독 배포 취소. 후기 97 5종 성공 및 6843 unit 통과는 검증 소스로만 사용. 공식 0.9.0과 실제 9개 충돌 해결한 clean c1ede6f5dfbedadbadf5987cdbff90682e208b82, exact merge parents/트리 검증. 호스트 관련 421/421 통과, isolated Android 52036609675 시작. 정식/공개96 불변, 실제 기기·APK 및 모든 기능 확인 후 배포, 항목 미완료.

- 2026-12-27 09:58 KST: 사용자 공식 업데이트 통합 요청. 0.9.0 tag c7231bb6b5937b17510cadb86012bca36dca0b0d 검증, 실제 merge-tree 9개 충돌 (380 AI / 620 upstream commits), AI data/signing/UI/기존 공식 기능 및 기존 정상 게임 저장 유지, 세이브 스테이트 공식 경고 적용, 별도 branch에서 통합 검증 예정. 공식 버전 미통합, 체크리스트 완료 아님.

- 2026-12-27 09:45 KST: 97 52030042726 Gradle 11m21s 성공, Ubisoft pack decoder 후검증 실패. 정상 TAR padding에서 동일 재현, 두 회귀 기존 실패→수정 후 runtime_inputs 36/36 통과, 잘린 zstd 거부 유지. 미공개 97 번호 유지하고 검증된 전체 설정 점수 후보까지 포함한 3cc5715ea38073c8ae06b196ea9b5e13af94779d canonical 재검증 시작 (build 52033372663/unit 52033372527/native 52033372577/model 52033372529/XR 52033372528). 공개 96 유지, 실기/서명 확인 전 완료 아님.

- 2026-12-27 09:28 KST: 전체 설정 점수 52029982425, receipt 8107484120, Android 6843 pass/1 skip/0 failure, 신규 3/3. 다음 clean 5a91b49f54d5b3279e4cd091690cf4d606fdda83에서 97 기준 소스 통합 완료. 97 공개 검증 대기; 실제 FPS·게임 설정 및 기기 검증 미완료, F 항목 유지.

- 2026-12-27 09:14 KST: 점수 추천 52028188165 실제 XML 6840 pass/3 fail/1 skip, 신규 3건 JVM Android JSONObject stub 실패. Robolectric API34 fixture 변경 후 [후속 통합 검사](https://github.com/jcy565/DroidDeck/actions/runs/52029982425). 대기 지연 최소를 위해 97 기본 검증 후보 버전 예약, canonical 단일 패키징 [APK](https://github.com/jcy565/DroidDeck/actions/runs/52030042726), [unit](https://github.com/jcy565/DroidDeck/actions/runs/52030042662), [native](https://github.com/jcy565/DroidDeck/actions/runs/52030042718), [model](https://github.com/jcy565/DroidDeck/actions/runs/52030042728) 병렬 시작. 96 공개 유지, 97 점수 추천과 대화창 수정 미포함, 실제 유효성 검사 후 공개.


- 2026-12-27 09:08 KST: [97 기본 수정 Android](https://github.com/jcy565/DroidDeck/actions/runs/52027773447) 실제 XML 6840 pass/1 skip/0 fail. 전체 설정 점수 통합 52028188165 진행. 사용자 배포 속도 요청: 검증된 clean 후보만 기존 패키징 전용 branch에서 최종 APK/Android/native/model 병렬 검사 1회, 동일 APK 격리 중복 빌드 생략 가능. 최종 ZIP/APK/서명 출처 검사 및 공개 카탈로그 기존 96 보존 유지.


- 2026-12-27 08:58 KST: 52026314896 실제 XML UnitySetupDiagnosisTest 8/8, 전체 6836 pass/4 fail/1 skip (동일한 기존 stale 진단 기대값 오류). [EOS 정정 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52027773447) 진행 중. 점수 추천 52027333998은 기존 콜백 API 컴파일 불일치로 테스트 실행 전에 실패, 호환 overload 복구 후 [통합 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52028188165). 실기 적용 아직 미확인.


- 2026-12-27 08:55 KST: 백업 진단 Android run 52025863909 실제 XML 6835 pass/4 fail/1 skip, 네 건 모두 그래픽 stale 진단 타입이 ModelFailure로 구체화되어 기존 기대 예외 타입 불일치. 기존 안전 차단 유지, 정확한 hint/cause/원본 검증으로 테스트 정정 후 [재검사](https://github.com/jcy565/DroidDeck/actions/runs/52027773447). 실제 위쳐 적용 미확인.


- 2026-12-27 08:51 KST: 전체 확인 설정 점수 기반 빠른 추천 후보 [코드](https://github.com/jcy565/DroidDeck/commit/25e7c9ed633ddd32d6caed54a0e4cec7be3160df), [통합 Android 회귀](https://github.com/jcy565/DroidDeck/actions/runs/52027333998) 시작. 6개 초과 적용/원복 테스트 포함; 점수는 기기 압박 기반 추정. 기존 AI 상세 경로는 별도 모드이며 전수 검토·실측 보정·지원 범위 확장 미완료(F01–F10).

- 2026-12-27 08:46 KST: 사용자 NVIDIA식 전체 그래픽 설정 검토 요청(F01–F10). 단일 6개 후보 제한 제거, 모든 발견 필드 처리/미지원 사유, 하드웨어·실측 기반 공통 빠른 추천, 불확실 설정만 AI 배치. 대화창 Codex 실행 실제 한도 오류, 재개 예정.

- 2026-12-27 08:42 KST: [모델 삭제 회귀](https://github.com/jcy565/DroidDeck/actions/runs/52024753165) 실제 XML 6837 pass/1 skip/0 fail, B06 실기 미확인. 97 통합 검사 52026314896 대기.

- 2026-12-27 08:41 KST: 아스트로 XUnity `DD-XUNITY-ONLINE` (EpicOnlineServicesConfig.json): 공식 SDK 설정 경로·형식만 엄격히 식별, 보호/온라인 차단과 오프라인 승인 유지. 위쳐 백업 읽기 재확인·구체 오류 진단과 모델 삭제 포함 [97 통합 회귀 검사](https://github.com/jcy565/DroidDeck/actions/runs/52026314896) 진행 중. 대화창 자체 미표시 재보고, Q4 모델 검증 완료 상태에도 발생; 별개 ChatGPT `DD-GPT-LOGIN-TOKEN-DNS-OPEN` 확인. 대화 UI 진입 경로 우선 Codex 수정 시작, 실기 성공 아님.


- 2026-12-27 08:32 KST: [96 최종검증](https://github.com/jcy565/DroidDeck/actions/runs/52025298128) 성공, public catalog96 raw 일치 및 [ZIP 전달](https://nightly.link/jcy565/DroidDeck/suites/140639234430/artifacts/17942470061), 6832 Android pass/1 skip/0 fail. [XUnity 로더·온라인 통합 Android](https://github.com/jcy565/DroidDeck/actions/runs/52023478066) 6835 pass/1 skip, 사용자 파일 원인 미확인. 위쳐3 실기 352초 후 720p/RTAO/SSR 3개 추천 성공, 이전 백업 경로 확인 불가로 적용·복원 보류(F07/F08/I04), 실제 적용 미확인. 미사용 모델 통합 검사 대기, 60 open.

- 2026-12-27 08:26 KST: 실제 Witcher3 Q6_K 540초 GRAPHICS_PLAN failure, 파일 변경 없음. 모델 3.72GB file/peak3.32GB/가용2.48GB, RAM 압박 가능성; Q4 권장, 실패 원인 분리 필요. B06 미사용 모델 개별 삭제 사용자 요구 추가, clean25622b0e foreground/selected/승인 보호, [통합 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/52024753165) 진행. 96 별도, 공개95/60 open/실기 미검증.

- 2026-12-27 08:23 KST: Witcher3 실제 S23+ 추천 474초 진행, 75토큰/95초 단계, RAM2179MiB·후보6. 이전 180초 초과 진행 관측, 완료 미확인. B05/F04/I04 속도 원인 조사: 모델 Q4/Q6 및 완료 후 전체 로그 요청. 시간 연장만으로 최적화 완료/속도 개선 주장 금지.

- 2026-12-27 08:15 KST: Crying Suns 실기 온라인 재검사 DD-XUNITY-ON-PLUGIN 확인, config 이전 기록/DLL pin 단계 실패. E01/E05/I04 정확한 관리 파일 누락·불일치·읽기/기록 오류 표시 clean7eb9fc52. [통합 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/52023478066) 진행, 사용자 파일 확인 전 임의 제거·복원 금지. 96 별도, 공개95/60 open.

- 2026-12-27 08:12 KST: Crying Suns 실기 Proton 로더 [DD-XUNITY-PROFILE-FILES], 온라인 UNKNOWN, 0초 실패. E01/E04/E05/I04: 제거용 exact config 검사와 로더 활성화 분리, known endpoint/lang 일치 및 pinned DLL/receipt/dir/recovery guard 유지, 구체적 실패 단계와 쓰기 직전 log 보강 clean cef27686. [Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/52023226708) 진행. 실제 사용자 파일 원인 및 기기 미확정, 96과 별도 97 후보. 공개95/60 open.

- 2026-12-27 08:04 KST: [96 격리 APK 검사](https://github.com/jcy565/DroidDeck/actions/runs/52021960371) 직접/익명/서명/ARM64/guest exact 성공. clean23f3b330 FF, [정식 96 빌드](https://github.com/jcy565/DroidDeck/actions/runs/52022143159) 4종 진행. 공개95/60 open/실기 미검증. 직접 모드 초안 변경은 별도 보존.

- 2026-12-27 08:01 KST: 96 두 기능 격리 4종 성공, 실제 6832 Android pass/1 skip/0 fail, HanpaJob16/16 KoreanPatchFlow50/50 ChatJobs11/11 GeneralAiChatFlow9/9. [독립 APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/52021960371) 진행. 공개95/60 open/실기 미검증. 신규 직접 모드 초안 별도 보존.

- 2026-12-27 07:33 KST: [모드 clock 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52016723430) 6836 pass/2 fail/1 skip, 동일 모드 dialog idle 남아 신규 모드 코드 별도 보존 및 출시 보류. 한패/게임 상세 AI만 포함 clean96 23f3b330에 엄격한 fixture 검사 이관. [96 격리 전체 패키지](https://github.com/jcy565/DroidDeck/actions/runs/52018758306) 4종 시작. 공개95/60 open/실기 미검증.

- 2026-12-27 07:16 KST: 모드 dialog 실제 버튼/창/활성/닫힘을 명시 프레임으로 검증하는 test-only clean9e888336, host148 보고. [통합 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52016723430). 반복 실패 시 모드 변경 보류하고 수동 한패/게임 상세 AI 별도 검증 후보 검토. 공개95/60 open/실기 미검증.

- 2026-12-27 07:12 KST: [Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52014365790) 6836 pass/2 fail/1 skip. 모드 첫 화면 생성은 해결, 실제 dialog 열기 후 idle 2건 잔존. Codex 최소 수정 진행, 검증 약화 금지. 공개95/60 open/실기 미확인.

- 2026-12-27 06:56 KST: clean 764dcb01 초기 모드 UI loading·검토 단계 문구 및 결정적 IO 테스트 보강, 실제 버튼/취소/재진입/승인 유지, host148 보고. [통합 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52014365790) 진행. 공개95/60 open/실기 미검증.

- 2026-12-27 06:52 KST: [통합 Android](https://github.com/jcy565/DroidDeck/actions/runs/52012381009) 6836 pass/2 fail/1 skip, 이전 19건 회귀 및 PhysicalShortcuts 실패 해결. 신규 ModDraftFlowTest 최초 Compose idle 2건 원인 수정 Codex 진행, 실제 UI/원본/승인 검사 유지. 공개95/60 open/실기 미검증.

- 2026-12-27 06:38 KST: 통합 Android compileReleaseUnitTestKotlin LibraryVisibilityTest fixture key 누락 1건, test-only clean00c7fd87로 실제 entry-point game directory 소유 dispatch/종료 수정. [통합 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52012381009) 시작. 공개95/60 open/실제 UI 및 휴대폰 미검증.

- 2026-12-27 06:29 KST: 회귀 fixture에서 AI 설정 모델 자동 검증 예약 경합 재현 보고; test-only clean ff43d429, 생산 가드/원본 승인 유지, host226건 보고. [세 기능 통합 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/52011319121) 진행. 공개95/60 open/실기 미확인.

- 2026-12-27 06:24 KST: 로컬 모드 초안 clean86e7d001, Codex host223 보고. [수동 한패 Android](https://github.com/jcy565/DroidDeck/actions/runs/52008836396) 6803 pass/19 failures/1 skip. 첫 service pending intent 불일치 및 뒤따르는 공유 예약 문제 조사. 최신 세 기능 유지한 Codex 회귀 수정 inProgress; 통합 검사 대기, 공개95/60 open/실기 미검증.

- 2026-12-27 06:19 KST: 게임 상세 AI 서비스 clean bc555312 원격 확인, Codex host 219개 보고. [통합 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/52010030038) 진행. 다음 B08/H01/I04 ModStudioDialog 로컬 AI 초안만 서비스 이전 Codex 진행, 기존 외부 전송 동의/원본 승인 보호 유지. 공개95/60 open/실기 미검증.

- 2026-12-27 06:09 KST: 수동 한패 service a5b531d2 원격 확인, Codex host 198개 통과 보고, [격리 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/52008836396) 진행. 다음 B03/B08/I04 게임 상세 AI 질문/도구 계획의 화면 취소 경로 foreground service 이전 Codex 진행 중 (수동 한패 clean 기반). 공개95/60 open/실기 미검증.

- 2026-12-27 05:57 KST: 공개95 clean 기준 B08/D01–D05/I04 수동 한패 선택 원본·검토·초안 서비스 이전 Codex 재개, inProgress 확인. 기존 승인 및 원본 보호·백그라운드 CPU 유지 보존, 원격 결과/실기 아직 미검증. 공개95/60 open.

- 2026-12-27 04:52 KST: [95 최종검증](https://github.com/jcy565/DroidDeck/actions/runs/51999798156) 성공, public catalog95 raw 일치 및 [95 ZIP](https://nightly.link/jcy565/DroidDeck/suites/140564536928/artifacts/17932370726) 전달. 6815 Android pass/1 skip/0 fail/error, host Q4/Q6, stage logs/RAM 진단/Hanpa wake lock. 60개 open 및 실제 기기 완료 미검증. 다음 Codex 수동 한패 서비스화(B08/D01–D05/I04)는 clean95 기준.

- 2026-12-27 04:50 KST: Preview95 정식 4종 성공, Android 실제 XML 6815 pass/1 skip/0 failure, host Q4/Q6 성공. [최종 APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/51999798156) 진행. 공개94/60 open/휴대폰 미검증.

- 2026-12-27 04:19 KST: [95 격리 APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/51995865477) 직접·익명 ZIP, 서명, ARM64, guest asset 모두 통과. clean95 a8f0a7f7 FF, [정식 95 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51995993322) 4종 진행. 공개94/60 open/실기 미검증.

- 2026-12-27 04:17 KST: 95 격리 build/unit/native/model 모두 성공, 실제 unit 6815 pass/1 skip/0 failure, 모델 Q4/Q6 실제 host 검증 성공. [독립 95 APK 검사](https://github.com/jcy565/DroidDeck/actions/runs/51995865477) 진행. 공개94 유지, 60개 미완료 및 실기 미검증.

- 2026-12-27 03:52 KST: [한패 CPU 보호 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51990789840) 6815 pass/1 skip/0 error/fail, 실제 foreground service WakeLock held/released 및 원본 보존 검사 통과. 세 개선 묶음 clean95 a8f0a7f7, [격리 95 패키지](https://github.com/jcy565/DroidDeck/actions/runs/51992861862) 4종 진행. 공개94/60 open/실기 미검증.

- 2026-12-27 03:35 KST: [RAM 진단 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51988506328) 6814 pass/1 skip/0 failure. B08 한패 서비스에 누락된 화면 꺼짐 CPU 유지(기존 30분 제한 내) clean633ec9ca, [Android 서비스 검사](https://github.com/jcy565/DroidDeck/actions/runs/51990789840) 진행 중. 공개94 유지, 60개 및 실기 미검증.

- 2026-12-27 03:16 KST: [작업 단계 시간 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51986342674) 6813 pass/1 skip/0 failure, clean7abaee2a 보존. 실제 Android RAM 저메모리 기준 및 이전 관측치 차이 표시 clean d87c788e, [Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51988506328) 진행. 공개94/60개 미완료/실기 미검증.

- 2026-12-27 03:00 KST: 수동 한패 Codex 작업 중단(원격 변경 미확인), 안전한 별도 Dot 소규모 I04 단계별 경과시간/기록 생략 수 표시 7abaee2a, [격리 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51986342674) 진행. 공개94 유지, 60개 미완료.

- 2026-12-27 02:57 KST: [Preview94 공개 검증](https://github.com/jcy565/DroidDeck/actions/runs/51985757921) 성공, 6812 Android pass/1 skip/0 failure, 실제 Q4/Q6 및 서명·ZIP 일치. [94 ZIP](https://nightly.link/jcy565/DroidDeck/suites/140526392520/artifacts/17926850332) 전달. B08/D01–D05/I04 수동 한패 제작·검토의 Compose scope 남은 작업을 서비스 소유로 이전하는 Codex turn 01a2b37f-b91a-779f-8d97-71b0a3cc40de 실제 inProgress 확인. 60개 미완료 및 실기 미검증 유지.

- 2026-12-27 02:29 KST: [Preview93 최종 검증](https://github.com/jcy565/DroidDeck/actions/runs/51982491895) 성공, 공개 catalog93 및 [ZIP](https://nightly.link/jcy565/DroidDeck/suites/140508973710/artifacts/17925297374) 전달. 94 격리·재검사 성공 후 canonical bab6b972 FF 및 [94 정식 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51982700526) 4종 검사 시작. 공개93 유지, 60개 미완료·실기 미검증.

- 2026-12-27 02:27 KST: 93 정식 build/model attempt2 성공, [마지막 실제 APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/51982491895) 시작. [94 격리 APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/51982314299) 직접·익명 전송/서명/ARM64/guest 성공; 93 공개 후 순차 정식94 검증. 공개92 유지, 60개 미완료.

- 2026-12-27 02:25 KST: [94 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51980160723) 6812 pass/1 skip/0 failure, actual restore/clipboard 및 진척 기반 timeout 합성 검사 통과. [94 격리 APK 증거 검사](https://github.com/jcy565/DroidDeck/actions/runs/51982314299) 시작; 93 정식 재검사와 순차 배포, 공개92 유지. 60개 실기 미완료.

- 2026-12-27 02:08 KST: 94 격리 build/native/Q4/Q6 success, [Android](https://github.com/jcy565/DroidDeck/actions/runs/51976885194) 6811 pass/1 failure/1 skip. 원복 버튼 자동 갱신 전 클릭 타이밍, 기존 승인·원복·파일/클립보드 검사 유지한 test-only cleanbab6b972, [전체 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51980160723) 진행. 93 정식 build/model exact attempt2 재시험, 공개92 유지, 60개 미완료.

- 2026-12-27 01:51 KST: 93 정식 [Android](https://github.com/jcy565/DroidDeck/actions/runs/51976695507) 6802 pass/1 skip/0 failure, native success. [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51976695624) ECR pinned Debian data limit 5회, 컴파일 미실행. 모델 검사는 94 격리 전역 concurrency 경합으로 취소. 94 결과 후 정확한 93 재시험 1회만 검토, 공개92/60개 유지.

- 2026-12-27 01:41 KST: F04/B05/I04 원격824d749b 실제 진척 기반 그래픽 제한 코드 확인. 호스트 시간주입/실물 Q4/Q6 검사 보고 성공, 180초 이후는 합성만 확인. 일반 대화와 묶은 clean94 8db202db 및 [94 격리 4종](https://github.com/jcy565/DroidDeck/actions/runs/51976885274) 시작. 93 정식 검사가 먼저 진행 중, 공개92 유지, 실제 Galaxy 미검증/60개 미완료.

- 2026-12-27 01:39 KST: [93 격리 APK](https://github.com/jcy565/DroidDeck/actions/runs/51976536450) 실제 Kotlin 직접·익명 다운로드/ARM64/guest/CI signer 성공. 정식 clean090ae67c FF, [정식 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51976695624) 및 4종 검사 시작. 공개92 유지, 60개 미완료.

- 2026-12-27 01:38 KST: 93 격리 4종 성공; [Android](https://github.com/jcy565/DroidDeck/actions/runs/51972792290) 실제 XML 6802 pass/1 skip/0 failure, Q4/Q6 실제 host success, [APK 직접/익명 전송·서명 독립검사](https://github.com/jcy565/DroidDeck/actions/runs/51976536450) 시작. 공개92 및 60개 미완료 유지.

- 2026-12-27 01:35 KST: [일반 대화 백그라운드 Android](https://github.com/jcy565/DroidDeck/actions/runs/51973882160) 실제 XML 6,809 통과/1 skip/0 failure, ChatJobs6/6·GeneralAiChatFlow7/7·XUnity/한패/그래픽/모델 회귀 통과. clean66ded8f8 다음 묶음 보존; 미배포·실기/실제 모델 답변 미확인. 공개92와 60개 미완료 유지.

- 2026-12-27 01:17 KST: 일반 AI 대화 background 원격66ded8f8 확인, 호스트 99건 통과 보고(실제 모델·전체 Compose 미실행), [별도 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51973882160) 진행. 다음 F04/B05/I04 실제 진척 기반 그래픽 한도 Codex 작업 시작. 공개92 및 93 격리 후보 유지, 실기 미검증·60개 미완료.

- 2026-12-27 01:08 KST: XUnity 백그라운드 구현 원격 f914961f 확인, Codex 보고 호스트 67 통과(실제 Android UI 미실행). [93 격리 Android](https://github.com/jcy565/DroidDeck/actions/runs/51972792290)·build/native/Q4/Q6 모델 검사 시작; clean090ae67c, 공개92 유지. 다음 B02/B08/I04 일반 AI 대화 백그라운드 Codex 작업 별도 시작. 실기 미검증, 60개 유지.

- 2026-12-27 00:52 KST: B08/E03/E05 XUnity 장시간 작업 서비스 소유, 취소·재진입·검토 승인 및 원복 안전 개선 Codex 작업 시작. 검증된 post92 clean30465fcd 기준, 작업기록 복사와 묶음. 구현·검사·실기 미확인, 공개92와 60개 미완료 유지.

- 2026-12-26 23:00 KST: 공개92 유지, 다음 묶음 clean30465fcd 작업기록 복사 실제 UI/Android clipboard 검사 포함 6796 pass/1 skip/0 fail (run51954769270 attempt2, 외부429 복구). 미배포, 다음 XUnity background 작업과 묶음 예정. 60개 미완료 유지.

- 2026-12-26 22:29 KST: 공개 Preview92 배포 검증 완료 (canonical52ff7dfb, final51954384046, public catalog28012af7). 6796 Android pass/1 skip/0 failure, Q4/Q6 actual host success. 사용자 업데이트 및 위쳐3 작업기록 확인 요청. 실제 S23+ 설치/추론/번역/게임 성능 미검증, 기존 180s native timeout 유지. 60개 미완료 유지.

- 2026-12-26 22:00 KST: 92 재검사 6796 pass, 1 skip, 0 fail; 격리 실제 Kotlin ZIP 전송/서명/ARM64/guest/anonymous exact 검증 성공. canonical clean52ff7dfb FF 및 4종 gate 시작 (build51951223098/unit51951223196/native51951223066/model51951223049). 정식 APK 전송 검증 전, 공개91 유지; 60개 미완료, 실기 미검증.

- 2026-12-26 21:43 KST: 92 격리 build/native/model 성공, 실제 Android 6795 pass/1 skip/1 fail (completion callback test timing), test-only 동기화 52ff7dfb 후 full retest 51949325153 진행. APK ZIP CRC/SHA 및 build-info 일치; 실제 서명/전송 검증과 정식 배포 전, 공개91 유지. 실기 미검증. 60개 미완료 유지.

- 2026-12-26 21:07 KST: [통합 Android](https://github.com/jcy565/DroidDeck/actions/runs/51943444698) 실제 XML 6,796 통과·1 스킵·0 실패, 이전 30건 회복. 한패48/48 모델 화면2/2 그래픽 UI6/6 실시간 로그3/3. 실제 Q4/Q6 native/host 이미 같은 제품 source 통과. [92 격리 전체 패키징](https://github.com/jcy565/DroidDeck/actions/runs/51945397573) 시작, clean92 고정. 실제 Galaxy 기능 미검증, 정식91 및 60개 미완료 유지.

- 2026-12-26 20:51 KST: I04 실제 AI 작업로그 소스 구현, [실제 Q4/Q6](https://github.com/jcy565/DroidDeck/actions/runs/51942210643)·native 통과, Android Maven 429로 미실행. 이전 통합 Android 30건 실패(한패27/모델2/그래픽 compact assertion1); Steam fixture 소유 대상 정리 및 고·저RAM 두 입력 경로 테스트를 보강한 [전체 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51943444698) 진행. 60개 항목 유지, 정식91 불변.

- 2026-12-26 20:27 KST: 사용자 I04/B05/B08 실시간 실제 작업 로그 요청. Codex 실제 단계/시간/카운터·백그라운드 복귀 작업 시작, fixed deadline 대체는 검증된 진척 기반 정지 감지일 때만. 그래픽 실제 Q4/Q6 host/native 통과, Android는 신규 검사 private 함수 접근 컴파일 실패 확인하고 1라인 internal 변경; [통합 Android 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51940916042) 진행. 60개 유지, 공개91 불변.

- 2026-12-26 20:18 KST: 정식 91 사용자 실기 설치 확인, 180초 그래픽 추천 실패 재현. 축소 요청·단계별 오류 그래픽 native 통과, Android targeted/실제 Q4·Q6 대기. 한패·모델 백그라운드 통합 전 검사 29 실패(한패27, 모델2), Codex 테스트 예약 해제 보정 후 통합 clean 34591a757ee667ae83652bbd9f29dddac26fc31a Android full run51940230568 재검사 시작. 92 배포 전 실제 검증 필요. 완료 항목 추가 없음.

- 2026-12-26 20:16 KST: 91 설치 후 위쳐3 실기에서 180초 추천 시간 초과 재현, 설정 변경 없음, 여유 2192MiB, RAM·백그라운드 원인 확정 불가. F04/B05/I04 우선: [그래픽 저메모리 후보 축소·단계 오류 Android](https://github.com/jcy565/DroidDeck/actions/runs/51939730148), [실제 Q4/Q6 모델](https://github.com/jcy565/DroidDeck/actions/runs/51939730149) 및 native 검증 진행. 92 한패 서비스 fixture 27건 및 Robolectric 1건 회귀 수정 중, 모델 백그라운드 실제 Android 검사 병행. 공개91 유지, 60개 항목 미완료.

- 2026-12-26 19:53 KST: B08/D03/D04/G05 자동 언어 탐색·초안 제작의 백그라운드 서비스 통합, Codex 보고 호스트 122개 통과(실제 Android SDK 구성 실패). 원격 커밋 33508e2889eb11cb7249887a95b88f42f541ec3f 및 충돌 없는 통합 03d853f5b91294154cea3d8ef18142c6f5382f6a 확인. [92 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51937175136) 진행. 모델 다운로드·검증 백그라운드 J01/B08 별도 Codex 시작. 91번 원본 APK 검증 및 ZIP 별도 전달, 공개 서버 복구 확인 후 최종 재검사. 실기 미검증 및 60개 미완료 유지.
- 2026-12-26 16:48 KST: 실기 위쳐3 8개 설정 파일·12개 필드·등록 Proton 확인 후 추천 180초 ENGINE_DEADLINE, 설정 변경 없음. B05/F04 소형 프롬프트(시스템 문구 38% 축소, 선택/검증/승인 보호 유지) [91 Android](https://github.com/jcy565/DroidDeck/actions/runs/51917648054)·[실제 Q4/Q6 모델](https://github.com/jcy565/DroidDeck/actions/runs/51917647993) 검사 시작. 실기 시간/메모리 개선 보장 없음. 90 패키지와 별도, 공개84 유지. 60개 미완료 유지.
- 2026-12-26 16:27 KST: [90 Android](https://github.com/jcy565/DroidDeck/actions/runs/51913449506) 실제 XML 6,774 통과·1 스킵·0 실패. UniversalGraphicsFlow6/6(재진입/승인/원복 포함), OpenTTD3/3·GPT Panel7/7, GraphicsJob4/4·Coordinator3/3·XUnity 복구/SDK/로그 모두 통과. 모의 서비스 이전 대기 작업 테스트 문제 해결 확인. [90 격리 통합 패키지](https://github.com/jcy565/DroidDeck/actions/runs/51915410146) 4종 검사 시작. 실제 기기 앱 전환/연결/번역 미확인, 기타 장시간 작업 미완료, 공개84 유지. 60개 항목 유지.
- 2026-12-26 16:18 KST: [정식 Preview84 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51911599958)·[최종 직접·익명 ZIP/APK 검증](https://github.com/jcy565/DroidDeck/actions/runs/51914286175) 성공, 실제 Android XML 6,755 통과·1 스킵, 실제 Q4/Q6 추천 통과. 공개 catalog84 게시 및 익명 정확한 메타 확인; 사용자에게 업데이트 및 ZIP 링크 전달. 새 백그라운드/Astrea 수정은 90 후속 검사 진행, 실기 미확인; 60개 미완료 유지.
- 2026-12-26 16:08 KST: [89 Android](https://github.com/jcy565/DroidDeck/actions/runs/51911888222) XML 6,768 통과·6 실패·1 스킵. 새 진단으로 모의 OpenTTD 화면의 이전 서비스 대기 작업이 차단 원인임을 확인. 해당 테스트에서 실제 15초 startup watchdog과 종료를 검증하도록 고친 [90 Android](https://github.com/jcy565/DroidDeck/actions/runs/51913449506) 전체 재검사 시작. 기존 6개 UI 확인 유지, 테스트 성공/실기 작동 미확인. 84 정식 빌드 병행, 공개78 유지.
- 2026-12-26 15:53 KST: [87](https://github.com/jcy565/DroidDeck/actions/runs/51910124701)·[88](https://github.com/jcy565/DroidDeck/actions/runs/51910394018) 실제 XML 각각 6,768 통과·6 실패·1 스킵, 신규 XUnity 로그 1/1. 그래픽 화면 초기 대기 실패 6개 동일; 신규 진단에서 다른 분석 작업이 남아 초기 요청 차단 확인. Hades UI 검사에서 Android 모의 서비스 콜백 미전달 시 대기 작업 종료를 실제 15초 watchdog으로 검증하는 [89 Android](https://github.com/jcy565/DroidDeck/actions/runs/51911888222) 시작. 6개 기존 검사 유지, 원인 확정 및 실제 기기 기능은 미확인. 정식 84 검사 병행, 공개78 유지.
- 2026-12-26 15:51 KST: [84 격리 APK 직접·익명 전송 및 서명](https://github.com/jcy565/DroidDeck/actions/runs/51911477184) 성공. 원본 검증된 클린84로 안전 FF 후 [84 정식 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51911599958)·Android·native·실제 모델 4종 시작. 공개78 유지, 정식 APK·다운로드 검증 전 배포 금지. 85–88 별도 기능 검사, 60개 항목 유지.
- 2026-12-26 15:49 KST: [84 격리 통합 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51907997234)·Android 6,755 통과/1 스킵·native·실제 Q4/Q6 추천 모두 성공. [정확한 APK·직접 다운로드·익명 ZIP 검증](https://github.com/jcy565/DroidDeck/actions/runs/51911477184) 시작. 정식 빌드 및 검증 전 공개78 유지. 85–88 별도 후속 검사 및 실기 미완료, 전체 60개 유지.
- 2026-12-26 15:45 KST: [86 Android](https://github.com/jcy565/DroidDeck/actions/runs/51909331237) 실제 XML 6,767 통과·6 실패·1 스킵. XUnityOnlineConfig5/5·UnityRecoveryFlow2/2·UnitySetupDiagnosis7/7 전부 통과; 85와 동일한 UniversalGraphicsFlow 초기 화면 6개 타임아웃만 실패. 88 전체 재검사 진행, 실기 미확인. 60개 미완료 유지.
- 2026-12-26 15:39 KST: [85 Android](https://github.com/jcy565/DroidDeck/actions/runs/51908428695) 실제 XML 6,762 통과·6 실패·1 스킵. GPT Token14/14·Panel7/7·GraphicsJob4/4·Coordinator3/3 통과, UniversalGraphicsFlow6/6 초기 화면 분석 표시 타임아웃으로 실패. 실제 원인은 추가 진단 필요; 초기 화면이 STARTED 되기 전 시도하는 경로를 보완하고 정식 가드 유지한 [88 Android 전체 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51910394018) 시작. 실제 성능·기기 검증 없음. 미완료 60개 유지, 85 이후 배포 보류.
- 2026-12-26 15:38 KST: B08/D03/D04/G05 한패 백그라운드 Codex 중간 작업 중단, 기존 호스트 회귀 86개 통과 보고만 확인, 원격 커밋 및 신규 검사 없음. Dot 별도 I04/E05 [87 Android](https://github.com/jcy565/DroidDeck/actions/runs/51910124701) 시작, XUnity 변경/복구 단계별 고정 오류 코드·완료/중단 로컬 로그 저장(원문/경로/계정 제외), 실제 테스트 및 휴대폰 미확인. 60개 미완료 유지.
- 2026-12-26 15:29 KST: E01/E05 Codex 86 SDK 정확한 managed PE/CLR·assembly 식별 및 실제 보호 검사 유지, 온라인 번역 실패 단계 구분·중단 기록 검토/복원 개선. 호스트 32 통과(공식 pinned ZIP 6 포함), [86 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51909331237) 진행. 실제 Astrea Epic 설치·기존 오류·한국어 표시 미확인. 후속 Codex 한패 탐색/초안 공통 백그라운드 작업 시작. 84 전체 패키지/85 Android 검증 병행. 60개 미완료 유지.
- 2026-12-26 15:20 KST: Codex C01–C05 인증 취소/중복 전송 방지 및 B08 공통 백그라운드 최적화 첫 구현을 클린85로 통합. 호스트 합성 18+30 통과; [85 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51908428695) 진행. 장시간 그래픽 분석/추천만 서비스·진행 알림·취소·재진입 결과 지원 코드, 기기 강제종료 후 수동 재분석·기타 작업은 후속; 실제 S23+ 앱 전환·알림·로그인은 미확인. E01/E05 Astrea Epic SDK 판별 및 온라인 전환 단계별 진단 Codex 시작. 84 전체 패키지 검사 병행. 60개 미완료 유지.
- 2026-12-26 15:15 KST: [84 Android](https://github.com/jcy565/DroidDeck/actions/runs/51906600646) 실제 XML 6,755 통과·1 스킵·0 실패, GraphicsIni3/3·UniversalGraphicsFlow5/5. INI 주석/섹션/정확한 바이트 복원 및 DX12 미확인 후보 검토 합성 검사 성공. 클린 84 통합 패키지 검사 시작. 추가 E01 실기 제보: DD-XUNITY-ONLINE, `com.Epic.OnlineServices.dll` 검출(실제 게임/파일 유형 미확인). 기존 안전 검사를 유지하며 정확한 SDK 여부와 온라인·보호 구성 구분. 60개 미완료 유지.
- 2026-12-26 15:13 KST: [83 Android](https://github.com/jcy565/DroidDeck/actions/runs/51905920135) 실제 XML 6,751 통과·1 스킵·0 실패, InferenceRecovery7/7·GeneralAiChatFlow6/6·ModelVerification6/6. 메모리 부족 때 현재 가용 RAM 확인 및 읽기 전용 채팅 제한 재시도, 게임 시작 시 취소, 동일 입력/반복 실행 차단. 실제 Galaxy 복구 미확인; 84 Android 검사·Codex 작업 진행. 60개 미완료 유지.
- 2026-12-26 15:08 KST: [82 Android](https://github.com/jcy565/DroidDeck/actions/runs/51905390949) 실제 XML 6,744 통과·1 스킵·0 실패, UnityBundle6/6·UnityHanpa13/13·KoreanPatchFlow47/47. UTF-16 BOM 있는 Unity 메뉴 추출/검토/적용/복원, 중단 후 이어하기 및 비지원 입력 거부 합성 검사 성공. 실제 게임 한글 표시 미확인. 83/84·공통 백그라운드 작업 진행; 60개 미완료 유지.
- 2026-12-26 15:06 KST 실기 제보: 최적화 화면에서 설정 파일 8개·그래픽 항목 12개·게임 전용 Proton 경로와 추천 버튼 활성 확인. 실제 사용 파일 및 추천 적용/복원·성능은 미확인. 다른 앱을 열면 장시간 AI 최적화가 중단됨. 모든 장시간 작업 백그라운드 진행 요구로 P0 B08 추가. XUnity 온라인 번역 ON 시 기존 파일 또는 복구 상태 오류가 표시됨(정확한 원인 미확인), E05 추가. Codex에 공통 백그라운드 작업의 최적화 첫 구현 지시 전달. 미완료 60개.
- 2026-12-26 15:01 KST: [정식 Preview78 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51903210949)·[최종 APK·전송 검사](https://github.com/jcy565/DroidDeck/actions/runs/51906322057) 성공, Android XML 6,734 통과·1 스킵·0 실패, Q4/Q6 실제 추천 및 익명 전체 ZIP 일치. 공개 catalog 78 게시 확인; 실제 사용자가 설치 및 기능 확인 전. 82 Codex UTF-16 TextAsset [Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51905390949), 83 Codex AI 메모리 재시도 [Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51905920135) 진행, 범용 최적화 후속 Code 작업 진행. 체크리스트 58개 항목 유지.
- 2026-12-26 14:38 KST: [80 Android](https://github.com/jcy565/DroidDeck/actions/runs/51901866175) 6,739 통과·1 스킵, KoreanBuild30/30·KoreanPatchFlow46/46, [81 Android](https://github.com/jcy565/DroidDeck/actions/runs/51902485269) 6,740 통과·1 스킵, UnityLaunch9/9·UnityOnlineConfig3/3. D02/D03/E04 코드 및 합성 UI 검사 성공, 실기 미확인. 78 격리 실제 APK 검증 성공 후 [정식 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51903210949) 진행. 공개 75 유지. 58개 미완료 항목 그대로.
- 2026-12-26 14:25 KST: [79 Android](https://github.com/jcy565/DroidDeck/actions/runs/51901063596) 실제 XML 6,737 통과·1 스킵·0 실패, GraphicsInventory 19/19·UniversalGraphicsFlow 4/4. F01/F02/H04/I04 프로필·읽기 실패 진단의 합성 검사 성공; 실기 아직 미확인. [80 한패 검사](https://github.com/jcy565/DroidDeck/actions/runs/51901866175) 및 [81 XUnity 초기화 기록/온라인 변경 이전 기록 차단 검사](https://github.com/jcy565/DroidDeck/actions/runs/51902485269) 진행. E04/D02 등 미완료 유지. 공개 75 유지, 78 패키지 재검사 중.
- 2026-12-26 14:17 KST: [Preview78 통합 격리 재검사](https://github.com/jcy565/DroidDeck/actions/runs/51901001538) 진행. 실제 Q4/Q6 및 Android 6,734 통과(이전 동일 제품 소스 검사); 격리 workflow push 조건 불일치 수정 후 전체 재검사. 정식 75 유지. F01/F02/H04/I04: 별도 [79 Android](https://github.com/jcy565/DroidDeck/actions/runs/51901063596) 경로 탐색 결과/읽기 실패 진단 진행. D01/D02/D03: [80 코드 267599dd](https://github.com/jcy565/DroidDeck/commit/267599dd5082a549d85fa24c2f4a05683a98d47f) 일반 언어 후보/검사 범위/원문 행 합계/실패/별도 리소스 표시 및 불완전 자동 제작 보류. Android 아직 미확인. 실기 증거 없는 58개 항목 유지.
- 2026-12-26 13:02 실기 확인: 사용자 75 c040173 설치·개인키 등록·GitHub 연결 표시 및 직접 ZIP 선택 버튼 확인. 모델 Q4 검증 표시 유지, 다만 실제 데이터 보존/업데이트 방식 미확정. 최적화 Proton 경로 미확인·실제 필드 0, GPT DNS OPEN 실패 지속. 76 안전한 OS 저장 경로 별칭/설치 디렉터리 형제 compatdata 탐색·시스템 기본 네트워크 재시도 [Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51894257347) 진행; A03/A04/K02/F01/F02 등 완료 조건 유지.
- 정식 Preview 75: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51890558163), [최종 직접 ZIP/서명·guest 로더 검사](https://github.com/jcy565/DroidDeck/actions/runs/51893455294) 성공; Android 6,728 통과·1 스킵·0 실패. 중첩 renderer 설정, 쌍 해상도/FPS와 정확한 Proton 경로 재탐색, OAuth DNS OPEN 재시도, ZIP 선택 노출 개선. 공개 카탈로그 75 및 익명 실제 ZIP 검증; 실기 설치·인증·게임 추천/적용/복원 미확인, 항목 58개 유지.
- 정식 Preview 72: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51879072274), [최종 직접 ZIP/서명·guest 로더 검증](https://github.com/jcy565/DroidDeck/actions/runs/51880856068) 성공; Android 6,721 통과·1 스킵·0 실패. 공개 카탈로그 72·GitHub 인증 보존 개선, 익명 실제 ZIP 검증 완료. 69 사용자 조회 실패로 직접 서명 방식 전달; 실기기 설치·인증·게임 기능 미확인, 기능 항목 58개 유지.
- 정식 Preview 71: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51873447271), [직접 ZIP 전송/서명·guest 로더 검증](https://github.com/jcy565/DroidDeck/actions/runs/51877471355) 성공; Android 6,713 통과·1 스킵·0 실패, 실제 Q4/Q6 NAME COUNT EDIT 및 범용 그래픽 추천 검사 통과. Proton 로더 경로, DX11/12 실제 설정 탐색, Unity 무결성, 게임 채팅 복구, GPT 오류 진단 개선. 본폰에서 작동은 미확인, 기능 항목 58개 유지. 72 공개 catalog·GitHub 인증 유지 [Android](https://github.com/jcy565/DroidDeck/actions/runs/51873985538) 6,721 통과, [격리 전체 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51875777317) 진행.
- 정식 Preview 69: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51788159483), [실제 ZIP 전송/서명·guest 로더 검증](https://github.com/jcy565/DroidDeck/actions/runs/51790785845) 성공; Android 6,683 통과·1 스킵·0 실패. XUnity 기존 DLL 규칙 보존·로더 요청 병합 개선; 실제 사용자 게임 로더 실행/번역 미확인, 기능 58개 유지.
- 정식 Preview 68: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51778912525), [실제 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51784459775) 성공; Android 제한 재시도 6,681 통과·1 스킵·0 실패. ChatGPT 연결 실패 원인 분류/종료된 인증 복구 개선; 실제 사용자 계정 및 폰 미확인, 기능 58개 유지.
- 정식 Preview 67: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51765462988), [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51768877596) 성공; 6,679 통과·1 스킵·0 실패. 최신 대화 보존·제한 재시도 및 복원 회귀 검사 통과. 실제 사용자 폰 미확인, 기능 58개 유지.
- 정식 Preview 65: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51743203767), [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51747271859) 성공; 6,676 통과·1 스킵·0 실패. 2200자 초과 대사 분할/변수 보존 및 실패 시 부분 저장 방지. 실제 사용자 폰 미확인, 기능 58개 유지.
- 정식 Preview 64: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51732439974), [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51736152545) 성공; Android 6,672 통과·1 스킵·0 실패. XUnity 설치 후 게임별 Proton 로더 자동 설정 및 복원 검증. 실제 사용자 폰 미확인, 기능 58개 유지.
- 정식 Preview 63: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51721827106), [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51725257476) 성공; Android 6,670 통과·1 스킵·실패 0. SJSON 주석 보존, Unity 에셋 검색 예산 개선. 실제 사용자 폰 미확인, 기능 58개 유지.
- 정식 Preview 62: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51709307593), [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51713182977) 성공; Android 6,668 통과·1 스킵·실패 0. 일반 Unity 파일+별도 에셋 후보 검색, 그래픽 중복 키 안전성 개선. 실제 사용자 폰 미확인, 기능 58개 유지.
- 정식 Preview 61: [빌드](https://github.com/jcy565/DroidDeck/actions/runs/51694916966) attempt2 및 [직접 ZIP 전송/서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51700860633) 모두 성공; Android 6,666 통과·1 스킵·실패 0. GitHub 조회 캐시/한도 대응과 한패 숫자·변수 보존 수정. 사용자 기기 미확인, 기능 58개 유지.
- 정식 Preview 49: [빌드 및 테스트](https://github.com/jcy565/DroidDeck/actions/runs/51360813765), [실제 ZIP 전송 및 서명 확인](https://github.com/jcy565/DroidDeck/actions/runs/51366984534). Android 6,614 통과, 1 스킵, 실패 0. 실제 기기 전체 기능은 미검증.
- 실기 제보: 한패·AI 채팅 중 실제 사용 실패, XUnity Epic판 Crying Suns DD-XUNITY-FOLDER, AI 설정에 GPT 연결 버튼 없음, Hades II에서 FPS 제한만 표시. 경량 모델 Q4_K_M의 기기 검증 완료는 확인되었으나 실제 채팅/한패 작동 증거는 아님.
- Preview 50 클린 후보 [e3eb8abd](https://github.com/jcy565/DroidDeck/commit/e3eb8abde362030734e698b64920f8570286907e): UnityFS+OpenTTD+Epic XUnity 수정, 격리 [20073425](https://github.com/jcy565/DroidDeck/commit/2007342513fea4f614d62896cfe33a1c1f439bf8) CI 실행 미생성으로 승격 금지. XUnity 합성 호스트 4/4와 공식 ZIP 검증은 확인, 실제 Epic 게임 미확인.
- 중앙 GPT 연결 UI/실제 응답 시험·현재/대상 모델 이름 표시·FPS 제한만 가능한 경우의 공통 안내를 클린 [0d4a812d](https://github.com/jcy565/DroidDeck/commit/0d4a812d111effbe25b888a7831aeefc7b9b7e43) (`dot-preview50-core-settings`)에 저장. 격리 Android 전용 [4503e07c](https://github.com/jcy565/DroidDeck/commit/4503e07c6ce60e5c01367c1235f14cfdcc734497) (`dot-preview50-core-settings-check`)은 unit workflow 필터만 다르며 push 완료, 현재 실행 ID 미생성. 실제 Android 컴파일/시험·로그인·응답·실기·배포 모두 미확인. 체크리스트 항목 유지.
- 한패 실패 원인 보존(C01과 구별, B01/D03/I04 진단 단계): [db51d474](https://github.com/jcy565/DroidDeck/commit/db51d4745acd67aba32c53481c1612912c8e39db) (`dot-preview50-hanpa-diagnostics`, `0d4a812d`의 자식). 모델 워커·시간제한·메모리 실패와 출력 검증 실패의 첫 비민감 오류 코드 보존, 자동/개별/일괄 번역 검토 및 앱 로그에 표시, 회귀 테스트 소스 추가. Android 시험 미실행·미배포·실기 원인 미확정; 항목 제거 금지.
- **CI 중지 원인 확인 (12월 24일 19:49 KST):** [저장소 Actions 페이지](https://github.com/jcy565/DroidDeck/actions)가 포크의 GitHub Actions 사용량 규모로 워크플로가 중지되었으며 유지관리자가 다시 활성화할 수 있다고 안내. 오너에게 재활성화 경로를 전달함. 이전 격리 2개 SHA의 push runs 0 확인. 설정 재활성화 및 실제 새 검사 시작까지 A01 미완료. 정식 49 유지, 유료 결제나 검사 우회 금지.
- **Actions 재활성화 확인 19:52 KST:** 최신 한패 진단 clean db51d474 기반, 격리 `dot-preview50-hanpa-diagnostics-check` [1b89c567](https://github.com/jcy565/DroidDeck/commit/1b89c567ede2bedbe30bde9fcea396dc0e92f03a); 정확한 push [Android 51569464749](https://github.com/jcy565/DroidDeck/actions/runs/51569464749) 실행 중. A01 완료 증거 대장으로 이동. A02 및 실제 기능 항목은 검증 전 유지. 정식 49 변경 없음.
- **20:11 KST:** Android [51569464749](https://github.com/jcy565/DroidDeck/actions/runs/51569464749) 실패, XML 검증 6,627 통과·3 실패·1 스킵. 변경된 한패 오류 문구 기대값 2건 및 Hades II 비동기 안내 검사 1건을 확인; 클린 `1cb5fddd`에서 오류 코드/카운트/복원 확인을 유지하며 테스트 수정. 다음 정확한 Android [51572629764](https://github.com/jcy565/DroidDeck/actions/runs/51572629764) 실행 중. A02 및 모든 실기 항목 유지, 정식 49 유지.
- **20:28 KST:** [Android 51572629764](https://github.com/jcy565/DroidDeck/actions/runs/51572629764) 재검사 6,630 통과·실패 0·스킵 1, SHA-256 일치 XML 확인. 클린 `1cb5fddd`로 격리 전체 [Build](https://github.com/jcy565/DroidDeck/actions/runs/51575496506)·[Android](https://github.com/jcy565/DroidDeck/actions/runs/51575496500)·[Native](https://github.com/jcy565/DroidDeck/actions/runs/51575496672)·[Model](https://github.com/jcy565/DroidDeck/actions/runs/51575496616) 검사 시작. 정식 APK 승격 및 실기 확인 전 A02와 실제 기능 항목 유지.
- **20:56 KST:** 격리 4개 워크플로 모두 성공. Android 6,630 통과·1 스킵·실패 0, ZIP/APK SHA-256 및 build-info 확인. 실제 [aapt/apksigner 독립 검사](https://github.com/jcy565/DroidDeck/actions/runs/51579925014) 진행. 정식 49 유지, A02 및 실기 항목 유지.
- **20:58 KST:** [격리 APK 서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51579925014) 성공: v50 ARM64·v2/v3·기존 단일 CI 인증서. `ai-quality-apk-check`를 검증된 클린 `1cb5fddd`로 FF 후 [정식 빌드](https://github.com/jcy565/DroidDeck/actions/runs/51580163627) 및 Android/Native/Model 검사 시작. 정식 실제 다운로드 검증 전 A02 유지.
- **21:30 KST:** 정식 [Build](https://github.com/jcy565/DroidDeck/actions/runs/51580163627)·Android·Native·Model 4종 성공, XML 6,630 통과·실패 0·1 스킵. [실제 Kotlin 다운로드 경로 검증](https://github.com/jcy565/DroidDeck/actions/runs/51585516219) 진행. A02는 검증 성공 전 유지, 실기 항목 별도.
- **21:32 KST:** Preview 50 정식 APK 실제 앱 다운로드 전송 소스 검증 성공. [정식 검증 51585516219](https://github.com/jcy565/DroidDeck/actions/runs/51585516219), 실제 SHA·패키지 v50 ARM64·v2/v3 기존 CI 단일 인증서. A02 완료 증거 대장으로 이동; A03 및 실기 기능은 미완료.
- **21:40 KST:** 실제 경량 Q4_K_M [host 51585888847](https://github.com/jcy565/DroidDeck/actions/runs/51585888847) 성공, 인사 27.5초/숫자 변수 번역 10.6초, 모델 SHA·RSS 확인. 실기와 구별. 클린 `e87fd0b8`에서 일반 채팅 실패의 MODEL_OUTPUT·NO_MODEL 분리, 질문 보존/재시도/로그 검증용 [Android 51586999675](https://github.com/jcy565/DroidDeck/actions/runs/51586999675) 실행. B01/B02/B04/B07 및 실기 항목 유지.
- **21:48–21:52 KST 실기 제보:** Preview 50 ZIP 검증 완료가 표시되지만 완료 후 진행 막대가 계속 보이는 화면, XUnity DD-XUNITY-ONLINE/MULTIPLE_EXE, 위쳐 3은 내부 경로·버전·렌더러 미확인과 FPS 제한만, AI 대화 여전히 불가. 사용자에게 위쪽 인증 버튼 안내, 대화 오류 코드·발생 단계 요청. 업데이트 카드 수정 `915f679a` [Android 51588659053](https://github.com/jcy565/DroidDeck/actions/runs/51588659053) 진행; Unity 후보 `faf10edc`에는 정확한 SDK/Unity crash helper 분류 및 실제 대상 표시, 보호 감지·모호한 추가 exe·원본 보존은 그대로 유지. 실기 설치·기능은 미확인.
- **21:55–21:59 실기:** Q4 검증 완료·이전 2.53GB peak·현재 3.05→2.15GB 가용, 마지막 NAME-WORKER_LOW_MEMORY. 사용자가 추론 상한 약 4GB 요청. GPT 연결 버튼 실제 표시 확인, 미연결 및 브라우저 callback 확인; 응답 미검증. 클린 `7901a02e` 4GB 정책·정확한 오류/모델명·업데이트 카드·Unity 분류 통합, [Android](https://github.com/jcy565/DroidDeck/actions/runs/51590102673)·[native](https://github.com/jcy565/DroidDeck/actions/runs/51590102696)·[실제 Q4/Q6 model](https://github.com/jcy565/DroidDeck/actions/runs/51590102785) 진행. 실제 기기 반영/추론 성공은 미확인.
- **22:05 KST:** [업데이트 카드 Android 51588659053](https://github.com/jcy565/DroidDeck/actions/runs/51588659053) 전체 6,631 통과·1 스킵·실패 0, 카드/인증 4/4. 통합 4GB 실제 호스트 Q4 최고 2.95GB/Q6 최고 3.88GB, native·model 성공, Android 계속 진행. 사용자 GPT 작업 실패 재제보; 클린 `b72013fa`에서 실패 단계/HTTP 오류·pending issued client ID 처리·브라우저 안내 수정, 테스트 대기. 실제 폰 설치/계정 응답/추론은 미확인.
- **22:16–22:17 KST:** 4GB 통합 [Android](https://github.com/jcy565/DroidDeck/actions/runs/51590102673) 6,634 통과·1 스킵·실패 0, native·real Q4/Q6 model 성공. GPT login 진단 추가한 Preview 51 clean `5ed50feb`, [격리 build](https://github.com/jcy565/DroidDeck/actions/runs/51593105820)·[Android](https://github.com/jcy565/DroidDeck/actions/runs/51593105854)·Native·Model 진행. 범용 AI 최적화 별도 `3ccdcf33`: 안전 후보 탐색·실제 스칼라 분류·내장 AI 이유/추천안 검토 경로 및 두 형식 테스트 소스 추가, 적용·복원과 실기 아직 없음. F01~F09 유지, 51과 별도.
- **22:22 KST:** 범용 설정 파일의 실제 변경/원복 소스 `7aacb4dc` 추가: 검토한 exact scalar만 수정, 원본 SHA·바이트·BOM/CRLF·세이브 보호, 다중 게임 전용 경로 백업 및 충돌/rollback. [타깃 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51593777723) 진행. Runtime/driver 통합 및 실제 모델 추천/게임 검증은 미완료; F 항목 유지.
- **22:31–22:34 KST:** 범용 실제 설정 파일 합성 [GraphicsInventoryTest 3/3](https://github.com/jcy565/DroidDeck/actions/runs/51593777723) 통과, [실제 Q4/Q6 AI 설정 추천 검사](https://github.com/jcy565/DroidDeck/actions/runs/51595541980) 진행. 클린 `fef9ed85`에서 실제 게임파일 + 지원되는 게임별 DroidDeck 해상도/FPS 상한 동시 AI 선택과 일괄 승인/백업/원복 추가; [통합 타깃 Android 검사](https://github.com/jcy565/DroidDeck/actions/runs/51596108143) 진행. 실기·범용 드라이버·전후 FPS 미검증, F01~F09 유지.
- **22:43 KST:** 실제 그래픽 모델 [51595541980](https://github.com/jcy565/DroidDeck/actions/runs/51595541980) 실패: Q6 빈 변경+부연, Q4 예시 복제 및 타입 오류. 검증 거부가 정상. `0f8f9315`에서 기존 후보 허용 값과 목표 제약, JSON 전용 native grammar, strict choices 적용. [Android](https://github.com/jcy565/DroidDeck/actions/runs/51597356274)·[Native](https://github.com/jcy565/DroidDeck/actions/runs/51597356223)·[실제 Q4/Q6](https://github.com/jcy565/DroidDeck/actions/runs/51597356275) 재검증. F 항목 유지.
- **23:26 KST:** 정식 Preview 51 clean `5ed50febfcd2ec1cdacb90b9feae3579d4da43fe` 4종 통과(정식 Android 재실행 6,636 통과, 1 스킵, 실패/오류 0), [실제 Kotlin 직접 다운로드·APK 서명 검증](https://github.com/jcy565/DroidDeck/actions/runs/51604247393) 완료. 4GB 상한, 오탐 분류, 채팅/GPT 오류 진단, 업데이트 준비 카드 포함. 실제 기기 설치·기능 해결은 미확인. 범용 AI 최적화는 두 실물 모델 high/mixed 추천 검사를 통과했으며 [Preview 52 격리 패키지](https://github.com/jcy565/DroidDeck/actions/runs/51601128330) 검사 중. 기능 항목 58개 유지.
- **00:26 KST (12월 25일):** 정식 Preview52 clean `296ad4054d8fbeb0a6b8bec28a3adc7195f00bf1` [Android 6642 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51609488390), 실제 Q4/Q6 high/mixed/low 추천 성공, [실제 Kotlin 앱 직접 다운로드/서명](https://github.com/jcy565/DroidDeck/actions/runs/51614106355) 완료. 범용 실제 게임 설정·검증된 실행 설정 추천/적용/원복 범위 한정. 실제 휴대폰 설치/게임 설정/실측 FPS 미검증. Preview53 별도 격리 APK 검사 진행. 58개 기능 항목 유지.
- **03:23 KST (12월 25일):** 정식 Preview56 clean `f27128532a2e5995f77505f3d6d8844e706f1ca5` [Android 6652 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51639839007), [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51642959904) 완료. 읽기 전용 대화 저메모리 종료 후 제한된 작은 context 재시도, 실제 기기 복구/설치 미확인. 기능58개 유지.
- **04:00 KST (12월 25일):** 정식 Preview57 clean `f81dcba03acee44dc77d2d69cf84b5e4ec5e0db7` [Android 6653 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51645866241), [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51648548658) 완료. 등록된 앱 저장소 alias의 XUnity 실행 로그 경로 오류 수정, 실제 작동 미확인. 추가 게임 전용 Proton 그래픽 경로 회귀 [검사 6654 통과](https://github.com/jcy565/DroidDeck/actions/runs/51646271531), 57 미포함. 기능 58개 유지.
- **07:07 KST (12월 25일):** 정식 Preview60 [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51675318844) 통과; [Android 6659 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51672484296). Unreal 설정 범위/범용 최적화 UI 자동 재조사. 실제 기능 58개 인수 확인은 유지.
- **06:15 KST (12월 25일):** 정식 Preview59 [실제 Kotlin 직접 전송·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51668115340) 통과; [Android 6657 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51664347269). 대형 설치의 실제 설정 탐색 및 JSON 여러 줄 한패 처리 개선. 실기 검증 별도, 기능 58개 유지.
- **05:20 KST (12월 25일):** 정식 Preview58 clean `dae0e680774e907940ef016732a4cc3125f75f75` [Android 6654 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51656089737), [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51660231699) 완료. Epic 등 추가 게임의 실제 전용 Proton 경로 ID 불일치 수정, 원래 게임 ID FPS·파일 적용/원복 자동검사. 실기 확인 별도. 대형 게임 탐색 및 JSON 여러 줄 한패 [후속 회귀 6657 통과](https://github.com/jcy565/DroidDeck/actions/runs/51656623103), 58 미포함. 기능 58개 유지.
- **02:40 KST (12월 25일):** 정식 Preview55 clean `5a6030b1a6f26548e192c85a94d9f4fe98df806d` [Android 6651 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51632851486), [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51636228905) 완료. 내장 AI 실제 대화 시험 버튼, Q4/Q6 실제 한국어 응답 성공. 휴대폰 실제 답변/설치/게임 기능 별도. 58개 기능 항목 유지.
- **02:03 KST (12월 25일):** 정식 Preview54 clean `89f59956eea54d13363a0b3a5096b25de76cf9a1` [Android 재검사 6649 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51626008513), [실제 Kotlin 직접 다운로드·APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51630305471) 검증 완료. GNU MO 양 endian의 기존 한국어 UTF-8 카탈로그 및 검증된 기기 사실 기반 범용 그래픽 분석. 실기 설치·실제 게임 성능·한패 로드 미검증. 기능 58개 항목 유지.
- **00:44 KST (12월 25일):** 정식 Preview53 clean `54a7d46a8a9e935b120b45c733568ffc6aebf177` [Android 6646 통과/1 스킵/0 실패](https://github.com/jcy565/DroidDeck/actions/runs/51614616366), [실제 Kotlin 직접 다운로드 및 APK 서명](https://github.com/jcy565/DroidDeck/actions/runs/51617344522) 검증 완료. PO 기존 한국어 UTF-8 카탈로그 빈 단수 번역·최적화 단계별 진단 추가. 실제 게임 PO/MO 로드·기기 설치·성능 미확인. 기능 58개 항목 유지.
- **최신 방향:** 최적화는 게임별 전용 도구만 추가하는 방식으로 해결하지 않는다. AI가 설치된 게임의 실제 환경과 파일을 스스로 분석하고, 공통 포맷 어댑터와 검증된 실행 설정 도구를 선택하여 변경 계획을 세우는 범용 흐름이 중심이다. 게임별 특수 어댑터는 범용 흐름에서 필요할 때 보조적으로 쓸 수 있을 뿐이다.

## P0 — 현재 사용 불가 기능 복구(다음 배포의 필수 기준)

### A. 빌드/배포 재개
- [ ] A03 사용자 기존 설치본에서 백업/재설치 없이 개인 서명 업데이트·데이터 보존을 확인. 기존 설정과 모델 유지; 기기 승인/개인키 입력은 사용자 제어.
- [ ] A04 검증 완료 화면의 현재 업데이트 카드에서 다운로드 진행 막대 제거, 인증 후 설치 버튼과 상태의 분명한 표시; 게임 실행 중 금지, 오류 파일 보존·인증 재시도·기기 승인 유지. 실제 화면에서 완료 후 설치 진행 확인.

### B. 내장 AI 채팅·모델
- [ ] B01 정확한 실기 오류 재현: 모델은 검증 완료인데 채팅·한패가 안 되는 조건(버튼 상태/요청 제출/워커 응답/시간 제한/메모리/게임 세션)을 구분. 원인 확인 전 모델 재다운로드·검증 우회 금지.
- [ ] B02 일반 AI 버튼 → 창 → 입력 → 전송 → **실제 로컬 모델의 답변** 표시, 실패 시 질문 보존·오류 복사·재시도. 게임 실행 전후 경계, 화면 이동·중단도 검사.
- [ ] B03 게임 상세 AI 대화창에서 설치 게임의 이름·엔진·환경·지원 파일을 안전하게 읽고 질문에 맞는 실제 답변/도구 행동을 실행; 단순 채팅/모의 응답만으로 완료 처리 금지.
- [ ] B04 내장 모델 검증·추론 상태의 오류 단계 분리. 다운로드 무결성·준비·번역·설정 변경·일반 대화 확인을 구별하고 관련 없는 기능 실패가 이미 검증된 기능을 부당하게 막지 않도록 검토. 실제 안전 시험은 생략하지 않음.
- [ ] B05 RAM/디스크/워커 시간 초과·저메모리/프로세스 종료·게임 시작 시 취소의 정확한 로그와 자동 복구/재시도. 사용자 요청 **AI 추론 최대 약 4 GB**의 실제 native/Kotlin 상한과 저메모리 컨텍스트·작업 메모리 축소 검증. 숫자만 낮춰 실패가 늘지 않게 실제 두 프로필의 출력/RSS 검사, 현재 가용 RAM·이전 peak·실패 대상 구별 표시. 기존 경량 모델 우선 재사용 및 실기 확인.
- [ ] B06 현재 모델 및 전환 대상의 이름·양자화·크기·검증 상태 분명히 표시. 경량↔고성능 전환/중단/재시도 시 기존 정상 모델 파일 보존, 실제 선택값이 UI와 일치. 미사용 모델과 부분 다운로드의 개별 크기 확인·명시적 삭제 및 취소, 현재 선택 모델·게임·계정·설정 보호, AI 작업 중 삭제 방지, 재다운로드/검증 가능 상태 유지. 삭제는 저장 공간만 확보.
- [ ] B07 실제 모델에서 정상 응답, 재현 가능한 실패 후 복구, 한패 예제 실제 출력까지 테스트. 대역 응답과 분리; 동일 앱의 대표 Android 실기에서 확인.

- [ ] B08 장시간 작업 공통 백그라운드 실행: AI 최적화·한패 탐색/제작·모델 검증/다운로드·모드/번역도구 설치·앱 업데이트 등 사용자 시작 작업을 화면 전환/다른 앱/화면 꺼짐에도 지속. Android 지원 foreground service/알림으로 진행률·상태·취소·재진입 시 결과를 제공; 중복 실행 방지, 안전한 중단/체크포인트/재개, 게임 시작·램 부족 시 취소 및 복구. 강제종료/OS kill 이후 무조건 지속 보장 금지, 재개 시 stale 계획 재검증·승인 유지, 계정/원문 로그 금지. 대표 Galaxy 실기 검증.

### C. ChatGPT 연결 (계정 외부 사용 승인 별도)
- [ ] C01 AI 설정에서 로컬 모델 유무와 관계없이 찾기 쉬운 'ChatGPT 연결하기' 버튼·계정 상태·사용량 관리·연결 해제·다시 연결 제공. 실제 사용자 화면에서 확인.
- [ ] C02 공식 Sign in with ChatGPT 방식만으로 브라우저 로그인/명시적 plan 권한 승인/토큰 갱신/취소/해제/권한 거부 처리. 로그인 성공과 구독 사용 권한·실제 응답 성공 구분. [공식 문서](https://developers.openai.com/siwc/token-sharing-open-source/sign-in).
- [ ] C03 사용자가 직접 누르는 연결 시험으로 실제 짧은 응답을 확인. 401/403/429, 타임아웃, 네트워크, 구독 정지 표시. 게임 파일이나 대화 기록을 시험에 보내지 않음. 크레딧 사용 금지 조건과 사용자 동의 확인.
- [ ] C04 실제 연결 성공·권한 확인 뒤 어려운 게임 질문/한패/모드/최적화 분석에 사용자가 승인한 범위 내에서만 외부 도움 제공; 계정 사용량과 공급자·실패를 투명하게 표시. 무단 파일 전송·유료 전환·자동 반복 금지.
- [ ] C05 실제 사용자 기기에 연결/해제/재시도 및 실제 응답 테스트 완료. 지원되지 않는 계정/연결은 장애를 정확히 표시하고 내장 AI 정상 작동 경로 유지.

### D. 자동 한패 제작: 실제 게임에서 끝까지 동작
- [ ] D01 '한패 만들기' 한 번으로 선택된 게임의 언어 지원·엔진·파일 인벤토리를 조사. 공식 한국어 지원이면 안내하고 불필요한 패치 금지. 명백한 후보는 AI가 선택, 수동 선택은 모호한 경우만.
- [ ] D02 대사·메뉴·UI 텍스트 실제 추출량 확인. 작은 예제 4문장 등 일부 파일과 전체 게임 대사 구별; 탐색한 범위/누락/지원 불가 유형을 사용자에게 명확히 설명.
- [ ] D03 실제 내장 모델 번역 요청→원문·번역·문맥 검토→승인→실제 게임 파일 적용→실제 게임 한국어 표시. 실패 원인 코드/단계·성공/실패 수·누락을 분리; 빈 초안을 성공으로 표시하지 않음.
- [ ] D04 기존 한국어·사용자 수정·키/ID/변수/자리표시자/태그/제어문자/줄바꿈/인코딩 보존; 번역 자연스러움·용어 일관성·맥락 및 일괄 실패 후 이어하기.
- [ ] D05 원본·세이브·미번역 리소스를 보호하고 게임별 백업·검증 후 승인 적용·원본 복원. 게임 실행 중 금지, 변경 충돌 및 강제 종료 후 복구 검증.
- [ ] D06 실제 사용자 보유 게임 중 적어도 하나에서 한패 버튼부터 한글 표시/복원까지 성공을 입증; 다른 독립 포맷/엔진에서도 성공 전에는 범용 완성 주장 금지.

### E. 번역 도구 자동 설치 (한패 제작과 별도 메커니즘)
- [ ] E01 Epic Crying Suns DD-XUNITY-FOLDER 및 추가 DD-XUNITY-ONLINE/MULTIPLE_EXE 수정의 Android 테스트·실기 재검증, 실제 등록 경로/실행 파일/런타임·차단 파일 식별. 에픽/스팀을 정확히 구분하고 상점 SDK·Unity 보조 exe와 게임 실행 파일/보호 구성을 구별. 보호 요소나 불확실한 실행 대상이면 설치 금지.
- [ ] E02 지원 가능한 Unity Mono 및 IL2CPP 경로를 구분, 호환 버전 공식 BepInEx/XUnity ZIP·해시·아키텍처·필수 의존성 검증. 지원되지 않는 실행 환경에는 잘못된 도구 설치 금지.
- [ ] E03 '이 게임에 번역 도구 설치' 버튼으로 게임 폴더에 다운로드·설치·한국어 설정·원복. 중단, 재시도, 기존 파일 충돌, 다운로드 오류와 폴더 오류 분리. 단순 ZIP 저장으로 설치 완료 처리 금지.
- [ ] E04 실제 게임 실행 시 로더/플러그인 로드 상태·의존성 오류·현재 설치 이후 로그 확인. 실제 한국어 표시 여부까지 검증; 승인 없는 온라인 텍스트 전송 금지. 실시간 자체 번역 시스템은 제작 범위 밖.

- [ ] E05 XUnity 기존 설치에서 Google 온라인 번역 ON/OFF 변경 실패의 원인(공식 ZIP 다운로드/해시, 게임 실행 잠금, 검토 상태 변경, 플러그인·폴더 충돌, 설정 변경, 복구 저널)을 각각 구분하고 안전하게 검토/복구. 정상 생성·갱신 설정 때문에 실패했는지도 확인. 기존 변경·캐시를 보존하고 관리되지 않은 바이너리/외부 설정/복구 상태는 임의 덮어쓰지 않음. 명시적 전송 동의·정확한 원인 분류·현재 파일 확인·취소/원복 및 실제 온라인 한국어 표시 검증.

## P1 — 범용 AI 능력 및 실제 사용자 경험

### F. 범용 AI 게임 최적화(게임별 전용 프로필 나열이 목적 아님)
- [ ] F01 '게임 최적화' 한 번으로 AI가 실제 게임/엔진/버전/런타임·드라이버·기기 CPU/GPU/RAM/해상도·현재 설정과 사용자 목표(성능/화질)를 분석. 모르는 정보는 모른다고 표시하고 최소 정보만 요청.
- [ ] F02 공통 파일 분석 도구: 설치 루트와 정확히 등록된 게임 전용 Proton prefix의 설정 파일 후보를 자동 탐색/분류/읽기. 저장/계정/로그 민감 내용/다른 게임 경로는 제외. 파일 확장자만으로 의미 단정 금지.
- [ ] F03 INI/CFG/JSON/SJSON 등 실제 기존 형식별 공통 파서/어댑터(형식이 같으면 여러 게임에 재사용). 실제 관측 키·자료형·현재값·범위만 AI에 제공, 모델이 의미 및 변경 목표를 판단하고 불확실하면 적용 보류. 하드코딩된 특정 게임 외에는 무조건 FPS만 제안하는 방식 금지.
- [ ] F04 AI는 발견한 모든 그래픽 필드의 변경/유지/보류/미지원 여부와 이유를 평가하고, 각각의 변경 이유와 기대 효과/손실을 포함한 구조화된 추천 계획 생성. 6개 총량 제한 금지; 작은 배치로 전체를 처리하며 검토 범위 공개. 확인된 공통 설정의 빠른 추천 및 저장된 실측 정보를 활용. 720p/1080p 등 렌더 해상도, FPS 목표, 품질 프리셋, 텍스처·그림자·효과·VSync 등 실제 존재하는 게임 내부 설정 중 의미 있는 것만 분석. 숫자·필드를 임의 생성하거나 무관한 파일 수정 금지.
- [ ] F05 게임별 DroidDeck 실행 프로필(실제 렌더 해상도, FPS, 검증된 드라이버·필터 등)과 게임 내부 그래픽 설정을 하나의 계획으로 통합. 기존 런타임의 검증된 설정 소비 경로를 도구로 재사용. 미지원 드라이버/전역값은 변경 금지.
- [ ] F06 검토 UI에 변경 대상/기존 값→추천 값/이유/예상 성능·품질 변화/실측 여부를 항목별로 표시. FPS 상한은 성능 증가가 아님; 프레임 제한만 가능하면 자동 최적화 완료처럼 표시하지 않음.
- [ ] F07 한번 승인으로 각 변경을 해당 게임에만 적용·검증. 오래된 계획/파일 변경/실행 중/경로 충돌을 거부. 부분 적용 실패 발생 시 안전한 롤백, 양쪽 설정 일괄 원복, 다른 게임·전역·세이브 보호.
- [ ] F08 실제 성능/화질 결과는 동일 장면의 전후 FPS/프레임 시간/해상도/발열 등 가능한 측정으로 비교. 측정 불가면 예상치만 명시하고 보장하지 않는다. 실제 기기 적용 및 원복 시험.
- [ ] F09 Hades II에서 실제 게임 내부 설정과 DroidDeck 설정을 분석/검토하는 대표 검증 케이스. 공식 설정 파일 GlobalSettingsWin.sjson은 확인되었으나 실제 값 구조는 기기/합법적 샘플로 확인. 별도 게임 전용 UI 대신 공통 분석기 사용. [공식 지원 안내](https://www.supergiantgames.com/faqs/hades-ii/).
- [ ] F10 다른 독립 엔진/포맷의 보유 게임에서도 동일한 분석→계획→적용→복원 성공. 게임별 프로필 몇 개나 모의 테스트만으로 범용 최적화 완성 주장 금지.

### G. 한패의 폭넓은 형식 및 정확도
- [ ] G01 일반 언어 파일(JSON/INI/CSV/TSV/PO 등), 다국어/줄바꿈/복합 인코딩의 공통 탐지·번역·적용. 실제 자료와 검증된 형식에 한함.
- [ ] G02 별도 언어 파일이 없는 게임: Unity TextAsset/UnityFS/압축된 자원, 기타 엔진의 실제 지원 형식 탐지·재패킹·복원. 암호화·무결성 관리·비지원 인코딩은 임의 편집 금지. 현재 UnityFS는 합성 검증만 확인.
- [ ] G03 폰트·글꼴 대체·한글 자모 깨짐·UI 길이/줄바꿈 문제를 실제 한국어 화면에서 점검. 형식과 디자인을 보존하면서 번역 품질 향상.
- [ ] G04 이미지 속 텍스트 인식·번역·자연스러운 배치/가독성·원본 보존·미리보기·승인/복원. 지원 가능한 포맷만 처리, 자동 처리 불가능한 이미지는 근거와 대체 경로 제공.
- [ ] G05 게임 내 대화 문맥·고유명사·호칭·용어집·검수/사용자 수정 지속 저장. 일괄 번역 장시간 중단/재개, 진행률/오류/완료 범위, 중복 재번역 방지.
- [ ] G06 실제 지원 엔진/형식/미지원 범위와 실게임 테스트 표를 유지하고, 원본 재현 가능한 테스트로 신규 어댑터 추가. 범위 없는 '모든 게임 지원' 마케팅 금지.

### H. 모드 및 게임 작업 에이전트
- [ ] H01 자연어로 필요한 리소스/설정/모드 파일을 AI가 찾고, 안전한 읽기 도구/분석/계획/검토를 수행. 일반 대화와 실제 게임 작업 구분.
- [ ] H02 기존 모드 설치·ZIP 직접 다운로드/가져오기·충돌 검사 및 Steam Workshop 모드 지원 범위 확인. 공식 또는 신뢰 가능한 출처, 파일 점검, 원본 백업, 취소/원복.
- [ ] H03 자연어 모드 제작: 지원 포맷으로 안전한 초안/변경 및 검증 가능한 실제 적용/복구. 실행 코드 및 범위 밖 파일 임의 변경·온라인 멀티플레이 영향 금지.
- [ ] H04 게임 파일 검색/로그 분석/엔진 진단/실행 환경 분석·실제 도구 결과를 사용자가 이해할 수 있는 문장과 검토 화면으로 제공. 오류 코드 없더라도 실패 원인을 단계별 로그로 확인.
- [ ] H05 작업 중지/변경 승인/작업 기록/백업에서 원본 복구가 새 대화 시작 이후에도 동작. 사용자 정보 전송은 별도 동의.

### I. 사용자 UI/UX 및 로그
- [ ] I01 공식 DroidDeck 시각 스타일 유지(원본 게임 정보/실행 탭·탐색·컨트롤러). 핵심 버튼 '한패 만들기', '게임 최적화', 모드, AI 대화/입력, 별도 AI 설정만 명확하게. 가독성 높은 대비·버튼 위계.
- [ ] I02 게임별 최적화는 Run/게임 상세 설정과 통합하고 모델/고급 설정·파일 목록은 필요 시만 노출. 예외 외에 파일과 모델을 수동으로 매번 선택할 필요 없도록.
- [ ] I03 실제 휴대폰 세로/가로 레이아웃·화면 밖 버튼·키보드·진행률·오류·뒤로가기·재진입 검증. 연결 버튼이 코드에만 있거나 깊은 경로에 숨어 있지 않음.
- [ ] I04 오류 코드뿐 아니라 명확한 시간/작업/실패 단계/한국어 원인/다음 조치 앱 로그. 실제 작업 단계(모델 로드/설정 읽기/추론/출력 검증), 검증된 작업 카운터·최근 진척 및 경과시간을 실시간으로 표시하고 백그라운드 후 재진입 시 동일 작업 로그 복원. 추측 진행률·실측 아닌 값·내부 추론·원문 게임 데이터/토큰/비밀번호 제외. 복사/필터/관리 편의 및 대표 Galaxy 실기 검증.
- [ ] I05 승인/제안/작업 중/실제로 적용됨/검증 실패를 일관되게 표시. 중복 진입/실행 방지, 진행 상황 화면 이탈에도 유지.

## P2 — 유지보수, 성능, 장기 안정성

### J. AI 모델 관리
- [ ] J01 게임별 모델 설치 X, 앱 전체 단일 활성 모델 재사용. 모델 다운로드 중단/재개/백그라운드·파일 무결성/HF 신뢰 출처/모델 버전 검증.
- [ ] J02 실제 기기 성능/메모리 기준으로 지원 가능한 모델 추천 및 검증된 새 모델 자동 업데이트. 더 좋은 모델 후보가 항상 적합하다고 가정하지 않음. 실패하면 기존 검증 모델 유지/복귀.
- [ ] J03 게임 실행 중 워커 정리 및 GPU/메모리 경쟁 방지, 게임 종료 후 정상 재사용. 로그에 단계·시간·피크 RSS, 실제 속도/번역 품질 비교.

### K. 업데이트/원본 기능 유지
- [ ] K01 공식 DroidDeck 최신 업데이트 추적·안전한 자동 후보 생성, 변경 범위·충돌·AI 통합 회귀 확인. 실패 시 기존 안정적 Preview 유지, 공식 main을 강제 변경하지 않음.
- [ ] K02 앱 자체 Preview 확인→정식 ZIP/APK 직접 다운로드→검증→개인 서명→Android 설치의 Termux 없는 실제 사용자 흐름. 반복 다운로드 방지, GitHub 연결/요청 제한/오류·직접 ZIP 대체.
- [ ] K03 백그라운드 업데이트: 화면 이동/화면 꺼짐/알림 진행률/완료/취소·재진입. 사용자 인증 취소 후 검증된 APK 보관 및 재인증, 강제종료 안전, 파일 손상 시 재검증.
- [ ] K04 기존 세이브·설정·모델·개인 서명키 보존, 공식 기능 전체 회귀(게임 실행, Steam/Epic, 입력/컨트롤러, 기존 메뉴와 파일 관리). 설치 오류 시 원인과 안전한 복구, 강제 삭제 금지.
- [ ] K05 실제 사용 과정 재검증을 우선으로 버그와 완료된 기능만 다음 테스트 버전에 통합. 릴리스 후 회귀 재오픈; 사용자 기기 확인 없는 결과는 명확하게 분리.

## 완료 증거 대장 (미완료 목록과 별도)
- A02 | 정식 Preview84 `c82c540249777005fd4a2f3bd17f4f739b0e7921`; [최종 정확한 직접 및 익명 APK 전송 검증](https://github.com/jcy565/DroidDeck/actions/runs/51914286175) 성공(2026-12-26 16:18 KST), 공개 catalog84 동일 SHA 및 단일 기존 CI signer, Android XML 6,755 통과·1 스킵. 실제 개인 서명/설치/게임 기능은 별도.
- A02 | 정식 Preview78 `b80aa8a773e4c6f613a0af4df739bf5f9e09fd84`; [최종 APK·직접 전송·익명 전송 검사51906322057](https://github.com/jcy565/DroidDeck/actions/runs/51906322057) 성공(2026-12-26 15:01 KST). 공개 catalog 78 동일 SHA 및 기존 단일 CI cert 확인. 개인 서명·실제 설치·기능 검증 별도.
- A02 | 정식 Preview75 `c04017372ef14d0598f42991407224d3289d0f9e`; [최종 직접 전송·APK 검증 51893455294](https://github.com/jcy565/DroidDeck/actions/runs/51893455294) 성공(2026-12-26 12:58 KST). 공개 catalog 75 게시, 동일 익명 ZIP SHA 검증 완료. 개인키 유지, 실제 설치 및 기능 검증 별도.
- A02 | 정식 Preview72 `6d2292bb5cd2b519471557230449e7ebef09c59c`; [최종 직접 전송·APK 검증 51880856068](https://github.com/jcy565/DroidDeck/actions/runs/51880856068) 성공(2026-12-26 11:01 KST). 공개 catalog 72 게시 및 로그인 없는 동일 ZIP SHA 검증 완료; 사용자 개인키 유지, 실제 설치·기능 미완료.
- A02 | 정식 Preview71 `d1ac1361099792c0315c7d1629db027627550ff0`; [canonical 직접 전송·APK 검증 51877471355](https://github.com/jcy565/DroidDeck/actions/runs/51877471355) 성공(2026-12-26 10:28 KST). 이전 검증된 APK 기준 superseded, 실제 기기 설치·기능은 별도 미완료. 개인키 유지. 공개 catalog 71 게시 및 로그인 없는 동일 ZIP SHA 검증 완료.
- A02 | 정식 Preview69 4종 및 실제 Kotlin 다운로드·APK 서명·guest 로더 asset 검증 | `10946ddf0d8611b2645c7960f7054c56facaa5ec` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51788159483), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51788159485) 6683 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51790785845) | 실제 설치·Proton 실행·번역 별도 | 2026-12-25 22:16 KST.
- A02 | 정식 Preview68 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `f24a391221e02b2d982019bc2398020b108cc369` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51778912525), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51778912491) attempt2 6681 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51784459775) | 실제 설치·실계정 응답 별도 | 2026-12-25 21:24 KST.
- A02 | 정식 Preview67 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `0f497913f772131b95491a66efa520a84a34e59d` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51765462988), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51765462978) 6679 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51768877596) | 실제 설치·기능 확인 별도 | 2026-12-25 19:16 KST.
- A02 | 정식 Preview65 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `8e6df7055134606519e50ab2335e4d6ba7be61cc` | [Build attempt2](https://github.com/jcy565/DroidDeck/actions/runs/51743203767), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51743203754) 6676 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51747271859) | 실제 설치·기능 확인 별도 | 2026-12-25 16:27 KST.
- A02 | 정식 Preview64 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `48f44a5c6473d344ac0aa861962c5d46cbb679a5` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51732439974), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51732439976) 6672 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51736152545) | 실제 설치·기능 확인 별도 | 2026-12-25 15:02 KST.
- A02 | 정식 Preview63 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `8cbe4767773bb984421060af8a4a8ce994e0f789` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51721827106), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51721826998) 6670 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51725257476) | 실제 설치·기능 확인 별도 | 2026-12-25 13:35 KST.
- A02 | 정식 Preview62 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `52bab426b6523d4b75f3bc69662e2eafb2dc5c44` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51709307593), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51709307538) 6668 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51713182977) | 실제 설치·기능 확인 별도 | 2026-12-25 11:58 KST.
- A02 | 정식 Preview61 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `13367d754271962d30c8c84f599f34f4f84ac061` | [Build attempt2](https://github.com/jcy565/DroidDeck/actions/runs/51694916966), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51694916917) 6666 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51700860633) | 실제 설치·기능 확인 별도 | 2026-12-25 10:21 KST.
- A02 | 정식 Preview60 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `0ee3d95007c26d6aa7d2e9a986c1350616f4a90a` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51672484407), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51672484296) 6659 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51675318844) | 실제 설치·기능 확인 별도 | 2026-12-25 07:07 KST.
- A02 | 정식 Preview59 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `3d20ce9bc156e30ae19bfc1ebec3a022ed4454d4` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51664347168), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51664347269) 6657 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51668115340) | 실제 설치·기능 확인 별도 | 2026-12-25 06:15 KST.
- A02 | 정식 Preview58 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `dae0e680774e907940ef016732a4cc3125f75f75` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51656089902), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51656089737) 6654 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51660231699) | 실제 설치·기능 확인 별도 | 2026-12-25 05:20 KST.
- A02 | 정식 Preview57 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `f81dcba03acee44dc77d2d69cf84b5e4ec5e0db7` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51645866439), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51645866241) 6653 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51648548658) | 실제 설치·기능 확인 별도 | 2026-12-25 04:00 KST.
- A02 | 정식 Preview56 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `f27128532a2e5995f77505f3d6d8844e706f1ca5` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51639839444), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51639839007) 6652 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51642959904) | 실제 설치·기능 확인 별도 | 2026-12-25 03:23 KST.
- A02 | 정식 Preview55 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `5a6030b1a6f26548e192c85a94d9f4fe98df806d` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51632851469), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51632851486) 6651 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51636228905) | 실제 설치·기능 확인 별도 | 2026-12-25 02:40 KST.
- A02 | 정식 Preview54 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `89f59956eea54d13363a0b3a5096b25de76cf9a1` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51626008522), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51626008513) 6649 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51630305471) | 실제 설치·기능 확인 별도 | 2026-12-25 02:03 KST.
- A02 | 정식 Preview53 4종 및 실제 Kotlin 다운로드·APK 서명 검증 | `54a7d46a8a9e935b120b45c733568ffc6aebf177` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51614616480), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51614616366) 6646 통과·1 스킵·0 실패, [실제 앱 검사](https://github.com/jcy565/DroidDeck/actions/runs/51617344522) | 실제 설치·기능 확인 별도 | 2026-12-25 00:44 KST.
- A02 | 정식 Preview52 격리/정식 test 4종 및 실제 Kotlin 전송·APK 서명 검증 | `296ad4054d8fbeb0a6b8bec28a3adc7195f00bf1` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51609488453), [Android](https://github.com/jcy565/DroidDeck/actions/runs/51609488390) 6642 통과·1 스킵·0 실패, [Kotlin APK 검사](https://github.com/jcy565/DroidDeck/actions/runs/51614106355) | 실기 설치·기능 A03 별도 | 2026-12-25 00:26 KST.
- A02 | 정식 Preview 51 재검사 및 실제 앱 다운로드·APK 인증 | `5ed50febfcd2ec1cdacb90b9feae3579d4da43fe` | [Build](https://github.com/jcy565/DroidDeck/actions/runs/51598280928), [Android attempt2](https://github.com/jcy565/DroidDeck/actions/runs/51598280894) 6636 통과·1 스킵·실패 0, [실제 Kotlin 검증](https://github.com/jcy565/DroidDeck/actions/runs/51604247393) | 실제 기기 설치·기능 확인은 A03 및 별도 | 2026-12-24 23:26 KST.
- A02 | 정식 Preview 50 격리/정식 CI 4종, APK 및 실제 Kotlin 다운로드 경로 검증 | `1cb5fdddc1ae43fd8a3bc2bac8b8215bd7c17fa1` | [정식 build 51580163627](https://github.com/jcy565/DroidDeck/actions/runs/51580163627), [Android 51580163607](https://github.com/jcy565/DroidDeck/actions/runs/51580163607) 6630 통과·1 스킵·실패 0, [정식 APK 검증 51585516219](https://github.com/jcy565/DroidDeck/actions/runs/51585516219) | 실제 기기 설치·기능 확인은 A03 및 별도 항목 | 2026-12-24 21:32 KST.
- A01 | 중지 원인 확인 및 정상 실행 재개 | 1b89c567ede2bedbe30bde9fcea396dc0e92f03a | [Android 51569464749](https://github.com/jcy565/DroidDeck/actions/runs/51569464749) 실행 중 확인 | 실기 해당 없음, 기능 검사 결과 대기 | 2026-12-24 19:52 KST.
- 정식 Preview 49 다운로드 및 CI 검증이라는 부분 단계: 위 체크포인트 링크 참조. 전체 사용자 기능을 완료로 처리하지 않음.
- 항목 완료 시 다음 형식으로 추가: `ID | 완료 조건 | 버전/커밋 | 검사 링크 | 실제 기기·게임 검증 증거 | 날짜`. 증거 없는 항목은 이 대장에 넣지 않는다.
