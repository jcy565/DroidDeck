# DroidDeck AI 0.8.0085 · Preview 26

## 배포 범위

패키지 `com.droiddeck.launcher.ai` · 기존 설치 기준 22 · 예약 버전 26. 공식판과 별도 설치된다. CI APK는 AOSP 테스트키로 서명한 재서명 대기본이다. 개인 서명 APK, 개인 서명 SHA-256, 공개 카탈로그 및 실기기 합격 기록은 아직 없다.

기존 인증서 SHA-256은 `cd12fbd645159467eb73cac63fee66fcca082cd5c0d2134f6a551bf01888d52a`이다. 앱은 이 인증서의 서명만 신뢰한다. 개인키를 서버에 올리거나 키를 교체하지 않는다. 앱과 모델의 카탈로그는 분리되어 있다.

## 한글 패치 만들기

1. 설치한 게임 상세 화면에서 AI 탭을 열고 내장 모델을 설치·검증한 뒤 “이 게임 한글 패치 만들어줘”라고 입력한다. 게임 실행 중에는 제작하지 않는다.
2. 엔진 단서와 언어 표를 확인한다. 모델이 원문을 고르면 초안을 만들기 시작한다. 한국어 파일이 있거나 선택이 불분명하면 목록에서 원문을 골라 **제작·이어하기**를 누른다. 제작은 파일별로 진행된다. 중단해도 저장한 초안은 남는다.
3. **설치 미리보기**에서 원문과 변경 내용을 확인하고 잘못된 번역은 고친다. **백업 후 설치**를 누른 뒤 게임에서 실제 표시를 확인한다. 문제가 있으면 게임을 종료하고 같은 파일의 **검토·복원 → 패치 제거 · 원본 복원**을 사용한다. 적용 후 파일이 외부에서 바뀌면 복원이 차단된다.

지원 범위는 UTF-8의 일부 properties, 중첩 문자열 JSON, 한 줄 2열 CSV·TSV, 단순 XML 언어 표다. 파일명이 언어 자료로 식별돼야 자동 탐색한다. 엔진 표식은 형식 추정을 돕는다. 번들 내부 재패킹과 이미지 한글화는 지원하지 않는다. [실제 모델과 시험 파일을 연결한 검증](https://github.com/jcy565/DroidDeck/actions/runs/50249231613)에서 파일 적용과 원복을 확인했다. 실제 게임 표시와 S23+는 미검증이다.

## 업데이트 경로

Preview 25에서 개인키 등록을 마쳤다면 앱의 **설정 → 업데이트 → Preview 확인**을 사용한다. 처음 설치하거나 기존 설치본에 기기 서명 기능이 없으면 아래 Termux 절차로 한 번 업데이트한다. CI ZIP의 APK를 바로 설치하지 않는다.

## 처음 한 번 덮어쓰기

기존 설치가 AI 패키지이고 같은 인증서로 서명된 경우에만 진행한다. 설치 창이 신규 설치로 나오거나 다른 서명을 요구하면 취소한다. 기존 앱을 삭제하거나 데이터를 지우지 않는다. 공식판에서 AI판으로 데이터가 자동 이전된다고 가정하지 않는다.

1. Termux에 `pkg install gh jq diffutils gawk aapt apksigner coreutils`로 도구를 준비하고 `gh auth login`으로 GitHub Actions 읽기 권한을 연결한다. 공유 Download 저장 권한이 없으면 `termux-setup-storage`로 허용한다. 개인 인증서 파일은 Termux 홈의 기존 파일을 그대로 사용한다.
2. 아래 [최초 도구 받기](#최초-도구-받기)를 실행한다. 이전 버전의 도구가 있다면 이번에 한 번 갱신한다. 기기 등록을 사용할 수 없을 때만 `bash ~/update-termux.sh`를 다시 실행한다. 새 임시 폴더에 동일 커밋의 네 검사를 통과한 빌드를 받는다. 서명 스크립트는 해당 커밋의 원문과 대조한다. 이전 ZIP을 섞지 않는다.
3. 이번 최초 설치의 암호는 Termux에서 입력한다. 개인 서명 검증 후 설치 창에서 **업데이트**를 선택한다. 설치 화면 호출이 막히면 출력된 `Download/DroidDeck-AI.…/DroidDeck-AI.apk`를 연다. 사용자가 거부하거나 저장 공간이 부족하면 기존 앱을 유지하고 다시 시도한다. 파일 생성과 설치 성공은 별개다.
4. 설치 직후 기존 라이브러리, 세이브, 설정, prefix, 패치 백업과 모델 상태를 비교한다. 같은 모델이 검증되어 있으면 다시 받지 않는다. 문제가 있으면 덮어쓰기 재시도 전에 로그를 보존한다. 앱을 지우거나 더 낮은 버전으로 강제 설치하지 않는다.

## 기기에 한 번 등록

1. 게임을 완전히 종료하고 화면 잠금이 설정돼 있는지 확인한다. 개인 서명한 Preview 26의 **설정 → 업데이트 → 이 기기에서 업데이트 서명 → 기존 개인키 등록**을 누른다.
2. Android 파일 선택기에서 Termux 홈의 `DroidDeck-AI-release.p12`를 선택한다. 공유 Download, 클라우드, GitHub 또는 채팅에 키를 복사하지 않는다. 로컬 파일 제공자가 보이지 않으면 등록을 취소하고 기존 Termux 방식으로 유지한다.
3. 등록 창에서 기존 P12 암호를 입력한다. 앱은 원본 파일과 암호를 영구 저장하지 않는다. Android Keystore의 앱 전용 서명키를 사용한다. 화면 잠금 삭제나 기기 교체에 대비해 Termux 원본을 안전하게 보관한다. **기기 등록 해제**는 앱 등록만 삭제한다.

## 다음 업데이트

1. 알림 또는 **Preview 확인**을 누른다. 이 기능은 공개 GitHub 저장소의 ai-quality-apk-check 브랜치와 네 검사 결과를 신뢰한다. 더 높은 versionCode가 필요하다. 공식 동기화 후보나 외부 PR은 직접 설치하지 않는다.
2. 버전과 용량, 커밋을 확인한 뒤 **다운로드하고 서명**을 누른다. 공개 빌드를 받기 위해 nightly.link에 접속한다. 이 서비스에는 IP와 요청한 공개 저장소·빌드 식별자가 보일 수 있다. 원치 않으면 GitHub Actions에서 해당 빌드의 droiddeck-apk ZIP을 받아 **직접 받은 ZIP 선택**을 사용한다. 두 경로 모두 GitHub API 연결과 원본 ZIP 해시 일치를 요구한다.
3. 설치 권한이 필요하면 Android 설정에서 허용 후 버튼을 다시 누른다. 검증 후 지문 또는 기기 잠금으로 인증한다. 키 사용 인증 유효 시간은 60초다. 이 앱과 동일한 UID로 실행되는 코드도 신뢰할 수 있는 경우에만 키를 등록한다. 출처가 불분명한 모드나 실행 파일을 사용한다면 Termux에서 서명하는 편이 안전하다.
4. 저장 상태 경고가 나오면 먼저 게임 내부에서 정상 저장했는지 확인한다. Android 설치 창에서 **업데이트**를 승인한다. 새 설치로 표시되면 취소한다. 같은 버전, 서명·해시 오류, GitHub 요청 제한, 만료된 ZIP, 저장 공간 부족 시 기존 앱을 삭제하지 않는다.

게시된 개인 서명 카탈로그와 기기 서명 Preview는 별도 경로다. 카탈로그가 비어 있어도 기기 서명 Preview는 별도로 조회할 수 있다. 자동 확인을 켜도 사용자 승인 없이 설치하지 않는다.

## 운영자 절차

- [공식 업데이트 감시](https://github.com/jcy565/DroidDeck/actions/workflows/ai-upstream-watch.yml)가 main에 등록됐다. 매일 한국 시간 03시 20분으로 설정했다. [12월 18일 예약 실행](https://github.com/jcy565/DroidDeck/actions/runs/50134355286)은 0.8.0085를 확인하고 성공했다. 새 태그 통합은 미검증이다. 새 정식 태그가 이미 포함돼 있으면 종료한다. 그 외에는 격리된 ai-upstream-* 후보에서만 병합과 검사를 진행한다.
- GitHub의 [예약 이벤트 조건](https://docs.github.com/en/actions/reference/workflows-and-actions/events-that-trigger-workflows#schedule)과 [토큰 이벤트 제약](https://docs.github.com/en/actions/how-tos/write-workflows/choose-when-workflows-run/trigger-a-workflow)에 따라 검증된 후보에서 네 워크플로를 직접 dispatch한다. 기본 브랜치의 dispatch 등록 파일은 AI 후보 ref로 실행할 때만 실제 구현을 사용한다. 충돌, 워크플로 또는 서명 도구 변경은 요약을 점검하고 수동 해결한다. 후보를 자동으로 stable에 반영하지 않는다.
- 정식 릴리스당 tools/offline-ai/version-code를 이전 배포보다 크게 한 번 예약한다. 2,100,000,000 이하의 정수만 허용한다. 같은 후보의 재시도는 예약 값을 유지한다. 새 공식 코드를 통합하면 upstream-base 및 bundle.py의 공식 태그를 함께 갱신하고 동일 SHA 검사를 재실행한다. 소스에 개인키, 사용자 파일, 비밀 API 키가 포함되지 않았는지 검토한다.
- 개인 서명 후 필요한 경우에만 검토한 저장소에서 `bash tools/offline-ai/prepare-catalog.sh <서명결과폴더> "변경 내용"`을 실행한다. Python 3, Java 17 이상과 대화형 Termux가 필요하다. CI 내용 일치 검사 후 로컬에서 별도 서명 승인을 받는다. 생성된 폴더 안의 APK와 catalog.json만 게시 대상이다. 공개 저장소에 게시해도 되는지 확인하고 승인받은 경우에만 `bash tools/offline-ai/publish-preview.sh --publish-preview <생성폴더>`를 실행한다. GitHub 쓰기 권한과 OpenSSL이 필요하다. 공개 게시 명령은 이번 개발에서 실행하지 않았다.
- CI 아티팩트는 30일 보관 설정이며 Releases와 다르다. 게시된 Preview의 sequence를 재사용할 수 없다. 장애 시 기존 카탈로그보다 높은 코드로 수정본을 재배포한다. 기존 stable 카탈로그를 Preview로 덮어쓰는 작업과 신뢰 키 회전은 지원하지 않는다.

## S23+ 필수 확인

- 기존 설치와 업데이트 후 `adb shell dumpsys package com.droiddeck.launcher.ai | grep -E 'versionCode|versionName|firstInstallTime|lastUpdateTime'` 결과를 비교한다. 사용자 소유 기기에서 USB 디버깅을 허용한 경우에만 실행한다.
- 라이브러리 AI와 Crying Suns의 AI 탭에서 각각 한글 질문, 후속 질문, 중단, 기록 복원·삭제를 확인한다. 후보 0개에서도 대화하고 게임 간 이력이 분리되어야 한다. 회전, 입력기, 스크롤, 작은 화면, 양쪽 테마 및 게임패드를 확인한다.
- 모델 다운로드 중단·재개, 디스크 부족, 네트워크 단절 후 복구를 시험한다. 추론 중 `adb shell dumpsys meminfo com.droiddeck.launcher.ai:offline_ai`와 `adb shell dumpsys thermalservice`를 기록한다. 게임 시작 후 `adb shell pidof com.droiddeck.launcher.ai:offline_ai`가 비는지 확인하고 실제 게임과 세이브 로드를 시험한다.
- 싱글 플레이용 복사본에서 FPS 설정, 언어 표, 모드 각각에 대해 미리보기 → 거부 → 승인 → 실제 게임 확인 → 복원 후 해시 비교를 기록한다. 모델이 제안한 값과 실제 측정값을 구분한다.
- 설치 취소, 용량 부족, 서버 오류와 재부팅 후 기존 데이터 보전을 확인한다. 오류 수집이 필요하면 `adb logcat -d -t 300 AndroidRuntime:E AppUpdates:W PackageInstaller:W '*:S'`를 사용한다. 로그에서 계정, 토큰과 개인 경로를 제거한 뒤 공유한다.

## 검증된 서명 대기 빌드

- [AI 코드 7c82ee5537efa129c4c06d28a75e6a48750fbcca](https://github.com/jcy565/DroidDeck/commit/7c82ee5537efa129c4c06d28a75e6a48750fbcca), 공식 기반 e922a4ad2d1b83b38f9a2c8c64b88ba2974ae474, 공식 태그 0.8.0085
- [빌드 50250719461](https://github.com/jcy565/DroidDeck/actions/runs/50250719461) · [APK ZIP 17205728978](https://github.com/jcy565/DroidDeck/actions/runs/50250719461/artifacts/17205728978) · [팩 17206033319](https://github.com/jcy565/DroidDeck/actions/runs/50250719461/artifacts/17206033319)
- ZIP 117,750,284 bytes · SHA-256 `9095fe9dc1c04f508bf8afc9b3b3592fae1d5bbe06b1351c1114d99d864e3ee0`
- 재서명 전 APK 117,742,692 bytes · SHA-256 `282ff5e87adcfae65fb54dbd381c2bb01c9be4cff16a80643f4e6431db0d37e5`
- CI 테스트 인증서 SHA-256 `a40da80a59d170caa950cf15c18c454d47a39b26989d8b640ecd745ba71bf5dc`. 개인 서명 후 결과는 signed.sha256에서 확인한다.
- [세부 시험 결과와 미검증 범위](IMPLEMENTATION_STATUS.md). CI 네 검사 통과. 단위 6,400건 통과, Windows 전용 1건 제외. CI 일회용 키 재서명과 변조 거부 통과. [Preview 25 Android 14 에뮬레이터 시험](https://github.com/jcy565/DroidDeck/actions/runs/50247357548)에서 실제 APK 재서명과 시험 앱의 데이터·키 보존 확인. 실제 게임 및 기기 업데이트는 미검증이다. S23+ 성능은 미측정이다.

## 최초 도구 받기

위 준비를 마친 Termux에서 다음 명령을 한 번 실행한다. 최신 AI 빌드의 CI 통과 여부를 확인한 뒤 로컬 서명 단계로 진행한다.

```bash
(
  set -euo pipefail
  cd "$HOME"
  tmp=$(mktemp "$HOME/.dd-updater.XXXXXX")
  trap 'rm -f "$tmp"' EXIT
  gh api 'repos/jcy565/DroidDeck/contents/tools/offline-ai/update-termux.sh?ref=7c82ee5537efa129c4c06d28a75e6a48750fbcca' --jq .content | base64 -d > "$tmp"
  printf '%s  %s\n' fc6d38b2c9722c82d6bfadde10e09b59da88a2c628884be7832790bb893b23c9 "$tmp" | sha256sum -c -
  mv "$tmp" "$HOME/update-termux.sh"
  bash "$HOME/update-termux.sh"
)
```
