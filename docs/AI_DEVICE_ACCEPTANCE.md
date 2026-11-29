# DroidDeck AI 실기기 검증 체크리스트

대상: Galaxy S23+ (8 GB RAM). D01 설치 차단 관측, D02~D08 미실행.

## 현재 설치 및 서명 상태

보안 검토가 진행 중이다. 빌드 46139567549 (`fc57f72`)는 보류 상태이며 현재 설치 또는 소유자 서명 대상은 없다. 아래 이전 빌드의 서명·설치 절차는 검증 이력으로 보존한다.

## 0. APK 확인 및 설치 전

- [ ] 정확한 소스 커밋과 Actions 실행 번호, APK SHA-256, 패키지 ID 및 서명 인증서 지문을 기록한다.
- [ ] 개발용 공개 테스트 키 서명 APK를 정식 배포판으로 간주하지 않는다. 실제 설치 시험은 신뢰할 수 있는 독립 서명과 정상적인 Android 설치 절차를 확인한 뒤 진행한다.
- [ ] 공식 앱과 독립판의 패키지 ID, 데이터 경로, 저장 파일 및 세이브 보호를 확인한다. 공식 앱 삭제, 데이터 초기화 또는 보안 설정 해제를 요구하지 않는다.
- [ ] 설치 실패 시 Android가 표시하는 정확한 오류를 기록하고 중단한다.

## 1. AI 및 텍스트 제작

- [ ] 복사한 테스트용 INI/CFG에서 현재 값과 제안 값이 일치하는지 확인. 취소하면 원본이 그대로인지 확인.
- [ ] 테스트용 CSV/TSV/JSON에서 원문 변수와 줄 순서 보존, 초안 저장/재개, ZIP 출력 확인. 원본과 출력본의 해시를 기록.
- [ ] ChatGPT 공유 시 미리보기와 공유된 본문이 일치하는지 확인. 민감한 데이터나 로그 전체를 공유하지 않는다.
- [ ] 다른 요청 ID, 오래된 원본, 누락된 변수 등의 응답이 적용되지 않는지 확인.
- [ ] 앱 재시작 후 저장된 요청·초안이 복원되는지 확인.
- [ ] 최신 staging 통합 이후 작업 목록 저장/복원과 오래된 원본 차단을 확인한다.

## 2. 이미지 제작

- [ ] 앱 내부 또는 사용자 소유의 복사본 PNG로 OCR → 영역 수정 → 번역 → 검토 → ZIP 내보내기.
- [ ] 일본어/중국어/라틴 문자, 회전, TGA 및 지원되는 DDS 파일을 개별 시험. 실제 지원 범위와 오류를 기록.
- [ ] 패치 불러오기, 백업, 읽기 전용 진단과 앱 내부 교체 시험이 구분되는지 확인.
- [ ] 게임 파일에 대한 실제 이미지 패치 적용/복원은 아직 UI 비활성. 실기에서 안전한 저장소와 세션 배제 조건을 검증하기 전 활성화하지 않는다.

## 3. 게임 실행 및 성능

- [ ] 같은 기기에서 공식판/검증된 독립판의 버전과 설정을 별도로 기록. 가능하면 동일 장면을 반복해 FPS와 P95 프레임타임을 측정.
- [ ] 메모리, 온도, GPU/CPU 관측값, 로그의 실패 신호를 기록. 조건이 다른 측정은 직접 비교하지 않는다.
- [ ] 실제 게임 실행 중 선택적 AI 분석과 저장소 검사 중단 여부 확인.
- [ ] 게임별 호환성 이력이 버전별로 분리되는지 확인.
- [ ] 게임 파일 수정 전에 사용자 승인 및 원본 백업이 요구되는지 확인. 위험한 자동 적용은 금지.

## 4. 결과 기록 양식

| 항목 | 기록 |
|---|---|
| 소스/Actions 실행 | 미검증 |
| APK 해시/인증서/패키지 | 미검증 |
| Android 버전 및 기기 | 미검증 |
| 테스트 ID 및 사용한 파일 복사본 | 미검증 |
| 실제 관측값 / 예상값 | 미검증 |
| 오류 로그(민감 정보 제거) | 미검증 |
| 원본/세이브 보존 확인 | 미검증 |
| 결과: 통과/실패/보류 | 미검증 |

AI 로컬 모델은 기본 비활성이며 별도의 실험적 빌드, 호환 모델, 라이선스·메모리·추론 검증이 선행되어야 한다.


## 5. 최신 빌드 확인 및 실기 시험 순서 (2026-11-28)

- 기준 성공판: [46096539410](https://github.com/jcy565/DroidDeck/actions/runs/46096539410), 소스 292e853b11ffc5640e2f77effa0b0430515dc85c, 전체 Android 4,263/4,263 통과. APK SHA-256: `21070a0e138ac0a83cc631d9d590d110e22ce6369fcd0aa13b7505f23578f9cf`. 내부 파일 1,012개 일치 확인.
- 성능 개선 통합 후보: [46098470596](https://github.com/jcy565/DroidDeck/actions/runs/46098470596), 소스 a44476097f9a64f1f383e5c86e8f02f57ddba83b. CI 인벤토리상 APK SHA-256 `8bb326baf83571552f9d7cdba2d213b7e35a758a3eae3de2265b547138dd8430`. Android 전체 테스트 실패로 종료. DB 테스트 2건의 AutoCloseable 형변환 예외와 BLE 작업 스레드의 예외가 실제 로그에 기록됐다. JUnit XML은 생성되지 않았다. 해당 APK는 진단용 아티팩트만 보존됐으며 실기 후보로 승인하지 않는다. 수정판의 전체 CI 성공과 신뢰 가능한 독립 서명이 먼저 필요하다.
- 두 개발판의 패키지는 `com.droiddeck.launcher.ai`, CI 공개 테스트 인증서 지문은 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`. 테스트 인증서는 배포 신뢰를 제공하지 않는다. 개인 키는 본인이 관리하며 공유하거나 저장소에 올리지 않는다. 신뢰 가능한 독립 서명 및 정상 설치 절차 확인이 선행되어야 한다.

| 시험 ID | 절차 | 합격 기준 | 상태 |
|---|---|---|---|
| D01 | 원본 앱·세이브 백업 및 설치 식별자 확인 | 원본 앱 삭제/초기화 없이 두 앱 분리, 오류 발생 시 중단 | 미검증 |
| D02 | 독립판 첫 실행 및 종료/재실행 | 충돌 없음, 원본 공유 저장소 변경 없음 | 미검증 |
| D03 | 복제한 INI/CFG 변경 미리보기·취소·적용·복구 | 취소 후 원본 해시 유지, 복구 후 백업 해시 일치 | 미검증 |
| D04 | 테스트용 텍스트 번역 및 ChatGPT 공유 | 변수 보존, 잘못된 응답 거부, 초안 재개 | 미검증 |
| D05 | 테스트용 이미지 OCR 및 ZIP 내보내기 | 검토한 영역과 출력 일치, 게임 파일 변경 없음 | 미검증 |
| D06 | 소유한 게임 실행 및 호환성 이력 | 결과/버전/오류 기록, 강제 적용 없음 | 미검증 |
| D07 | 같은 장면 성능 비교 | 게임/출력/드라이버/Proton 기록, 프레임 중단 시 측정 거부 | 미검증 |
| D08 | 게임 실행 중 AI/스토리지 검사 제한 | 기능 제한이 작동하고 세이브 보존 | 미검증 |

### RE7 검증 기록

D01~D03 통과 후 소유한 게임에서만 시험한다. 최초 실행은 설정을 변경하지 않고 관측한다. 실행 환경, Android 버전, 게임 버전, Proton, 그래픽 드라이버, 실제 출력 해상도, 게임 내부 렌더 설정을 별도로 기록한다. 검은 화면/무음/메모리 종료가 관측되면 오류 유형과 시간, 민감 정보를 제거한 관련 로그만 기록한다. 이전 오류가 재현되는지 확인하되 원인을 단정하지 않는다. 실행 실패 상태에서 FPS를 비교하지 않는다. 실행 성공 후 동일 장면의 반복 측정으로 FPS/P95를 기록한다. 실제 게임 파일에 변경을 적용하기 전 복제 파일에서 D03을 통과해야 한다. 실기 설치나 게임 실행 성공은 아직 확인되지 않았다.


## 6. 성공판 증거 재검증 및 신규 빌드 추적 (2026-11-28)

- [이전 성공 실행 46100476853](https://github.com/jcy565/DroidDeck/actions/runs/46100476853), 소스 `680e197d4553003f5ab92fef45619175806c86dd`: GitHub Actions 필수 9개 작업 성공. 실제 unit-test-results ZIP(15246255516)을 내려받아 SHA-256 `63bd8f6ccd8e02b81e6b56b171bcf71886aba1cb9aa6ac66c4faa7a6967f6580` 일치를 확인했다. XML 590개에서 4,271개 통과, 실패/오류/건너뜀 및 중복 테스트 ID 0건.
- 실제 APK ZIP(15245696763)의 SHA-256 `0ff091121bc94454922278dc728cc8579ed4de5dea0b67bc8f80920855abd2da` 및 인벤토리 ZIP(15246095092)의 SHA-256 `d2dadbc7b9ae9fa84cdd4bd47adf8c491b892e24a51f30ba92e6b4bf1056e62d`를 GitHub 제공 값과 대조해 일치 확인. 추출 APK의 SHA-256 `a269f6265016bf2a148d7d8764be9c42bf5ba349ce032c4a7adc519b77b9535f` 일치, 내부 파일 1,012개 이름/크기/해시 일치 및 중복 없음. 인벤토리 보고 패키지 `com.droiddeck.launcher.ai` 확인. Android SDK apksigner로 독립 서명을 검증하지 않았으므로 실기 설치 승인 또는 정식 배포 승인은 아님.
- [신규 실행 46108743293](https://github.com/jcy565/DroidDeck/actions/runs/46108743293), ai-device-validation-next / `0a87e1b1935d72dad4718d0e6a9a25e9097b8de3`: push 이벤트 시작 확인. 이 실행의 최종 APK와 테스트 결과는 아직 검증하지 않았다. 이전 4,271건 통과를 신규 커밋의 결과로 사용하지 않는다. D01~D08은 모두 미검증 유지. 새 CI가 끝나면 실제 ZIP 및 XML과 소스 일치 여부를 검증하고 독립 서명 및 실기 시험을 진행한다.


## 7. 현재 설치 후보 선정 기준 (2026-11-28)

- 46108743293은 최종 성공(9/9 필수 작업). OCR 비활성 APK이므로 D05의 최종 후보로 사용하지 않는다.
- 두 성공 실행 46100476853 및 46108743293의 실제 unit-test-results ZIP을 SHA-256 및 CRC 재검증 후 비교했다. 양쪽 모두 590개 XML, 4,271개 통과, 중복 0; (classname, name) 기준 공통 4,271개, 신규/누락 각각 0. OCR 활성 여부가 서로 다른 빌드에서 동일한 테스트 집합이 실행됐다는 증거이며, OCR 런타임 검증을 대신하지 않는다.
- 현재 최종 후보: [46111306535](https://github.com/jcy565/DroidDeck/actions/runs/46111306535), 소스 `3f3eaab6920c8f149dd5bd9ad34a77962b6baeb8`. 사전 필수 작업 7개 및 모의 서명 테스트 5개 성공, Android 컴파일 진행 중. APK/인벤토리 및 XML 생성 후 소스와 해시, OCR 모델, 테스트 ID 차집합 및 결과를 확인한다. 달라진 테스트 ID가 있다면 코드 변경과 대조한다.
- D01~D08은 여전히 미검증이다. 실제 독립 서명 도구 및 키는 이 작업 환경에서 확인되지 않았다. 실제 설치 및 게임 데이터 검증 없이 출시 승인하지 않는다.


## 8. OCR 활성 최종 CI 성공 및 아티팩트 검증 (2026-11-28)

- [46111306535](https://github.com/jcy565/DroidDeck/actions/runs/46111306535) / `3f3eaab6920c8f149dd5bd9ad34a77962b6baeb8` 최종 성공. 필수 9개 작업 통과, 공식 배포 4개 작업 생략.
- 실제 아티팩트 ZIP 3개를 다운로드해 GitHub SHA-256과 대조했다. APK 15250811269: `9bcb719ddcad35148d90ffed0da6494d4fc9bb2e0339c70d3448a6223b630616`; 인벤토리 15250111273: `86895699426e54052f6732577639794c9dcc0011dedff444d37f8253bd17f1ae`; 테스트 15250811254: `a46aaf76d64378c02945f69cc2e03223b49ba570202938c5fd35cb0c550ea126`. 모두 일치, ZIP CRC 정상, 중복 경로 없음.
- APK 실제 바이트 105537979, SHA-256 `a2b72cf82e4bdad9dd264c4bcc7774658ce7e8fdbf1c2b8dc2111f9da4fb1eaf`. 인벤토리 소스 커밋 일치. 내부 일반 파일 1012개 이름·크기·SHA-256 전체 일치, OCR 경로 39개 포함. 공식 비교 보고서상 독립 패키지 com.droiddeck.launcher.ai, 추가 권한 0, 공개 테스트 인증서 지문 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc.
- XML 590개를 직접 파싱하여 선언된 테스트 수 및 실패/오류/건너뜀 집계, 중복·빈 ID와 모순 상태를 검사했다. 4271/4271 통과, 실패·오류·건너뜀·중복 0. 이전 OCR 활성 성공판 46100476853 (ZIP SHA-256 63bd8f6ccd8e02b81e6b56b171bcf71886aba1cb9aa6ac66c4faa7a6967f6580)도 동일 방식 재검증: 동일 테스트 ID 4271개, 추가/누락/상태 변경 각각 0.
- 이 실행을 독립 서명 및 실기 검증의 기준 후보로 고정한다. CI 테스트 키 검증과 아티팩트 해시 확인은 독립 배포 서명과 다르다. 로컬 Android SDK apksigner는 PATH에서 확인되지 않았다. D01~D08은 미검증이며 설치/배포 승인 전 신뢰 가능한 개인 서명 및 실제 기기 결과가 필요하다. main 및 공식 릴리스 변경 없음.


## 9. 독립 배포 키 생성 및 서명 준비

기존 `tools/release/make-release-key.sh`는 공식 저장소 GitHub Secrets 등록용이므로 독립판에 사용하지 않는다. 신규 `tools/release/make-ai-release-key.sh`는 본인 관리 컴퓨터의 대화형 터미널에서만 실행하며 저장소 밖의 새 비공개 디렉터리에 PKCS12 개인 키와 공개 인증서·SHA-256을 생성한다. 기존 키가 있으면 새로 생성하지 않고 기존 키와 인증서를 사용한다. 암호는 keytool 대화형 입력으로만 입력하며 저장소, 채팅, 외부 서비스에 키 또는 암호를 보내지 않는다. 생성 중 중단되면 새 키가 생겼는지 확인하고 기존 파일을 덮어쓰지 않는다.

Linux 환경에서 JDK와 신뢰할 수 있는 Android SDK build-tools(aapt, apksigner), Python 3을 준비한다. 승인된 CI APK의 SHA-256은 이 문서 맨 위의 현재 소유자 서명 대상을 따른다. 개인 키를 안전하게 백업한 후 기존 sign-ai-apk.sh에 승인된 APK 경로, 새 출력 경로, 본인 키 경로, droiddeck-ai alias, 승인 APK 해시 및 본인이 확인한 공개 인증서 해시를 전달한다. 도구는 입력 및 출력 인증서, v2 검증, 독립 패키지 ID 및 서명 메타데이터를 제외한 payload 동일성을 확인한다. 별도 출력 APK를 재검증한 뒤에만 D01을 진행한다.

00e9742의 키 생성기를 실제 Java keytool로 일회용 테스트 디렉터리에서 시험했다. 최초 파이프 기반 시험은 keytool 재입력 문제로 실패하여 대화형 입력 전용으로 수정했다. 최종 Git blob 24fb472b52824a68abe0c5cfae0f33bfc255e4af와 동일한 파일로 대화형 생성, 공개 DER SHA-256, 개인 키 권한, 기존 경로 거부, 저장소 내부 경로 거부, 비대화형 입력 거부를 확인했다. 일회용 키는 시험 후 제거했고 실제 배포 키는 생성하지 않았다. 이 환경에는 apksigner와 aapt가 PATH에 없어 실제 APK 재서명은 미실행이다. 신규 키 생성 도구는 앱 코드와 기존 성공 CI를 변경하지 않는다.


## 10. 실제 APK의 독립 JAR(v1) 서명 검사

46111306535의 APK ZIP 및 추출 APK SHA-256을 8절의 고정값과 다시 대조했다. 로컬 OpenJDK 21.0.12.1의 jarsigner -verify -verbose -certs가 jar verified를 반환했으며 payload digest SHA-256, 서명 SHA256withRSA를 보고했다. keytool -printcert -jarfile의 인증서 SHA-256은 공개 테스트 키 a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc와 일치했다. 자체 서명 인증서, 신뢰 체인 미확립, 인증서 자체의 SHA1withRSA 및 JarFile/JarInputStream 해석 차이에 대한 경고도 있었으며 이를 무시하지 않는다.

Java JarFile(verify=true)으로 각 일반 ZIP 항목을 끝까지 읽고 서명 메타데이터 3개를 제외한 1,009개 payload 항목 각각의 단일 CodeSigner 및 인증서 지문을 직접 검사했다. 전부 일치했다. 별도 임시 복사본의 classes.dex 마지막 바이트를 변경한 음성 대조 시험은 SecurityException(SHA-256 digest error for classes.dex)으로 거부됐다. 임시 변경본은 삭제했고 원본은 변경하지 않았다.

이 검증은 JAR(v1) 서명 및 내용 무결성의 독립 확인일 뿐 Android APK v2/v3 서명 검증이나 개인 키로 재서명한 결과가 아니다. Android SDK apksigner/aapt는 로컬에서 찾지 못했다. 공식 Android 서명 검증 및 본인 관리 키를 사용한 재서명, D01~D08 실기 시험을 모두 남겨둔다. main과 성공 CI 소스는 변경하지 않는다.

### D01 패키지 상태 기록

승인된 본인 기기에서 독립판 설치 전과 설치 직후에 각각 `python3 tools/ai_device_packages.py`를 실행한다. 기기가 여러 대라면 `--serial`로 같은 기기를 지정한다. 두 결과를 구분해 기록하고 Android 사용자 번호가 같은지 확인한다. 숫자는 해당 패키지의 versionCode, null은 그 사용자에 대한 조회 결과에 패키지가 없음을 뜻한다. 조회 오류가 나면 결과를 보류한다.

공식판이 설치돼 있었다면 설치 후에도 같은 버전인지, 독립판이 별도 패키지로 표시되는지 확인한다. 도구는 앱을 설치·실행하거나 세이브를 읽지 않는다. D01 판정에는 기존 세이브와 원본 앱 확인도 필요하다.


## 11. 설치 전후 패키지 증거 비교 (후속 소스)

기존 46111306535 APK는 후속 기능 변경 전 소스 3f3eaab의 산출물이다. SDK 독립 검증 46113827368은 v2/v3 서명을 확인했으나 공개 테스트 인증서이며 개인 서명 및 실기는 미완료다. 후속 소스의 단위 테스트와 compileReleaseKotlin 통과를 새 APK 생성/설치로 간주하지 않는다.

같은 본인 기기와 Android 사용자에서 설치 전후의 읽기 전용 패키지 조회를 각각 before.json/after.json으로 저장한다. 승인된 APK의 versionCode는 실제 aapt 결과에서 확인한다. 오프라인 비교 예시는 `python3 tools/ai_device_packages.py --compare before.json after.json --expected-version VERSION_CODE` (VERSION_CODE는 실제 정수로 교체). 정상적인 최초 독립 설치에서 공식판 존재/버전 유지, 독립판 설치 전 부재 및 설치 후 기대 버전을 확인한다. 기존 독립판이 있으면 이 최초 설치용 비교는 통과하지 않는다; 삭제하거나 초기화하지 말고 별도 업데이트 시험을 계획한다. 기기 ID/서명/세이브는 도구가 확인하지 않으므로 결과가 통과해도 D01 전체 성공이 아니다. 실기 결과 D01~D08은 모두 미검증 유지.


## 12. 후속 소스 APK 빌드 준비

독립 검증 브랜치 `ai-independent-apk-verification-next`는 Build APK의 자동 push 허용 목록에 추가하지 않는다. 사용자 명시 승인 이후 GitHub Actions의 Build APK 수동 실행에서 정확한 브랜치를 선택한다. 기존 `rebuild_preloads` 기본 false를 유지한다. 해당 브랜치의 OCR 플래그는 true, 실험 로컬 AI는 기본 false, 독립 패키지는 com.droiddeck.launcher.ai. 실제 산출물에 대한 aapt/SDK 서명/인벤토리/전체 테스트 검증은 별도 필수다. 정식 main 서명/팩 게시/릴리스 조건 및 작성자·키 보호 검사는 그대로 유지한다. 실패한 테스트의 APK는 진단 전용이며 설치 후보가 아니다. 신규 빌드는 아직 시작하지 않았다.


## 13. 후속 APK 독립 검증

새 성공 빌드의 정확한 commit 및 APK/인벤토리 ZIP SHA-256과 신뢰할 공개 인증서 지문을 확보한다. 이전 후보의 해시는 재사용하지 않는다. verify-development-apk.py의 archive pin, apksigner 및 expected-cert 옵션에 --aapt와 --expected-version-code를 함께 지정하면 동일 검증 APK의 v2/v3 서명과 실제 package/versionCode를 검사한다. 기기 시험과 소유자 서명을 대체하지 않는다.


## 10. 실제 설치 차단 관측 (2026-11-28 KST)

- 사용자에게 안내한 후보: Actions 46139567549 / artifact 15262040627 / source fc57f72eca36b3930177bc521b752dfeca230044. 독립 검증 46141798512 성공. 사용자 기기에서 추출 APK의 해시는 별도로 측정하지 않았으므로 설치 시도 파일과 후보의 바이트 동일성은 아직 미확인.
- 사용자 화면: '악성 앱으로 의심' 및 설치 불가, 보호 제한을 끌 수 없다는 안내. D01은 설치 단계 실패로 기록한다. D02~D08 미실행; 실제 악성 여부 또는 탐지 주체/원인은 확정하지 않는다.
- 해당 후보 소스의 Manifest 및 접근성 설정을 읽기 전용 검토: 접근성 서비스(키 이벤트 및 창 콘텐츠 접근 선언), 광범위 저장소, 앱 설치/삭제 요청, 마이크/카메라 권한이 존재한다. 각각의 기능 필요성, 실제 사용 범위, 사용자 동의와 최소 권한을 검토해야 하며 탐지 원인이라고 단정하지 않는다. 네트워크 보안 설정의 평문 허용 선언은 localhost와 127.0.0.1에 한정된다. 병합 Manifest와 실제 동작, 네이티브 코드/외부 의존성의 추가 검토가 필요하다.
- 후보 사용/배포 보류. 보안 기능을 해제하거나 판정 회피를 위해 앱을 변형하지 않는다. 증거와 실제 APK 해시를 확보하고 보안 공급자에게 공식 판정 검토를 요청한다. 실제 취약점 및 과도한 권한은 기능 요구와 테스트를 근거로 수정한다. 공개 테스트 인증서 서명 통과는 안전성이나 설치 허가를 증명하지 않는다. 공식 앱 및 데이터 변경 금지.


### Android 17 compatibility and proot reproduction (2026-11-29 KST)
- CI 46206965058 completed successfully, both clean runners (jobs 141171763875 and 141171764008) reported binary_cache_used=false and matches_historical=true for both native members at fixed source 1340f092 and NDK 30.0.16248370. Hashes match previous review build exactly. This supports reproducibility of the historical native outputs, not an absence of defects or malware, not an explanation of the exact difference from the older upstream build, and not device acceptance.
- User reported Galaxy S23+ SM-S916N, 8 GB, Android 17/API 37, One UI 9.0, Knox 3.14/API 41, SELinux Enforcing. Treat as reported device environment, not test results. Current app compileSdk 34/minSdk 26/targetSdk 28; do not change target SDK merely to influence installation detection. Android 17 all-app changes include memory limits; official documentation https://developer.android.com/about/versions/17/behavior-changes-all identifies MemoryLimiter:AnonSwap in ApplicationExitInfo description with REASON_OTHER. Added distinct local log advice for this marker (5bb09b5), plus regression for separate and combined LOW_MEMORY signals (ebb9f72). This is read-only supplied-log text matching, not direct OS exit-history collection or a diagnosis of prior RE7 failure. New test execution not yet verified. No changes to memory enforcement, signatures, permissions, executable native components, security protection or APK. Device acceptance still blocked; maintain quarantine and official security review.
- Device testing should distinguish platform Android compatibility from Samsung Knox/One UI behavior, preserve default security settings, record install error verbatim without repeated attempts on rejected artifacts, and verify game memory limits, same-profile networking, storage consent and foreground lifecycle only after approval. No real-device or API 37 emulator tests performed. Quota unavailable; checkpoint saved.


### Android 17 audio compatibility review (2026-11-29 KST)
- CI 46207247605/job 141172658503 completed successfully; original JUnit log reports OK (139 tests), including the new memory limiter test. Host tests only, not API 37 device results.
- Official Android 17 all-app behavior changes include background audio hardening; https://developer.android.com/about/versions/17/behavior-changes-all. SessionService starts foreground notification before session audio setup, and startAudio uses a microphone preference plus RECORD_AUDIO permission. These source observations do not establish lifecycle correctness on One UI 9.0. PulseAudioComponent reports AAudio disconnection and failed DirectAudio/AAudio fallback; pactl output read precedes timeout wait, so its nominal timeout may not bound the whole call (not fixed in this checkpoint). Native audio lifecycle and mic cleanup still need review. Local network permission change applies to target API 37+, not automatically to current target 28; no target SDK changes made.
- LocalGameAdvisor recognizes AAUDIO_ERROR_DISCONNECTED, AUDIOFOCUS_REQUEST_FAILED, and the existing AAudio fallback failure marker independently from memory errors (ae0a9ce); added regression in GamePatchTest (1cb16d7). This is supplied-log diagnosis only; no platform policy or audio playback behavior modified. New test run not yet verified. No new APK, security protection or signing changes. Real device acceptance remains pending; quarantined build stays on hold. Quota unavailable; checkpoint saved.


### Bounded audio control response (2026-11-29 KST)
- Actual audio-diagnostic JVM CI 46207398617/job 141173134644 completed success, original log OK (140 tests).
- PulseAudioComponent.pactl previously read stdout to EOF before its five-second wait, allowing an indefinitely open pipe and unbounded memory use. New package-private BoundedProcessOutput.java (4c1ae2e) drains on a daemon reader, caps retained output to 256 KiB at the pactl call site (6c4bea8), uses a shared monotonic deadline for read and process termination, returns null on timeout/nonzero exit/oversize and attempts cleanup of the owned control process. No platform audio, microphone permission, security policy or native binary changes. Process startup and OS process destruction themselves are not covered by a strict real-time guarantee; a pathological uninterruptible pipe may leave a daemon reader until the OS closes it. No claim that this fixes the observed RE7 problem.
- Four host regression methods in BoundedProcessOutputTest.java (6d96742) cover successful/empty/nonzero output, cap, blocked pipe and EOF before process termination. Source-check workflow (a99fe96) includes focused test and change filters. Actual new test/Android compile results not verified yet. Next: inspect focused test and source compile CI, review guard lifecycle across stop/restart, continue accessibility/shared storage and native dependency provenance. No APK built or distributed; previous quarantine and normal device acceptance requirement remain. Quota unavailable; handover updated.


### PulseAudio sink guard lifecycle (2026-11-29 KST)
- Prior bounded-output source check 46207611252/job 141173800279 started, source compile in progress at inspection; targeted tests not yet verified.
- PulseAudioComponent previously used the current pid in its asynchronous fallback guard without a guard identity, so a previous guard could continue after a stop/restart. Commit df564a93a1bd663d15e7962aef96c96376b471ee serializes start/stop per component instance, tracks the guard thread, invalidates and interrupts it before stopping the daemon, attempts to terminate its owned pactl client, and checks the active guard identity before launching commands under the same monitor and accepting results. A previous guard's cleanup only clears its own thread/client identity. This reduces stale guard work within one component; it does not guarantee cancellation of commands already received by the audio server, cross-instance coordination, suspend-client lifetime, or OS-level process termination. Added interruption/cancellation host regression to BoundedProcessOutputTest (996c970ba1e932be17b52b5f49141bd27d3513e2); this tests collector interruption, not the full Android guard lifecycle.
- Actual source-check runs 46207708108 and 46207720749 in progress at inspection. No new tests counted as passed. Next: check all three source-check outcomes, validate repeated stop/start and suspend lifecycle on approved test environment, review native/shared-storage and accessibility. No APK built for distribution, no permission/signing/platform protection changes. Quarantined build remains on hold. Quota unavailable; handover saved.

### Galaxy 설치 차단 판정 문의

Galaxy S23+의 기존 화면에는 ‘악성 앱으로 의심’이라는 제목, 악성으로 신고되었거나 그와 유사하다는 설명, 설치 제한을 끌 수 없다는 안내가 보인다. 화면에 판정 기관, 탐지 항목, APK 지문은 표시되지 않는다. 이미 차단된 파일을 다시 실행할 필요 없이 기존 화면으로 문의할 수 있다.

삼성 멤버스 문의 문안:

> Galaxy S23+ (SM-S916N, Android 17, One UI 9.0)에서 독립 개발용 앱 com.droiddeck.launcher.ai 설치가 첨부 화면과 같이 차단됐습니다. 이 화면의 판정 담당 기관과 개발자가 해당 버전의 판정 근거를 문의할 수 있는 절차를 알려주세요.

당시 설치 시각과 화면이 있으면 함께 제공한다. 파일 지문이 필요하면 **차단 당시 선택한 APK**에서 확인한 SHA-256을 사용한다. 후속 빌드의 지문은 별도 후보를 식별한다. 사용자가 제출할 내용을 먼저 검토하고 회신에서 판정 주체, 대상 버전, 근거를 확인한 뒤 후속 조치를 기록한다.

[삼성전자서비스의 삼성 멤버스 오류 보내기 안내](https://www.samsungsvc.co.kr/solution/98474)
