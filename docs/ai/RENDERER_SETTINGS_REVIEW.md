# 렌더러별 설정 후보 탐색

기준 584cd3aa9001f657d29d61a813caee1bd0d78dfc. 위쳐 3 리마스터 제보에서 출발한 공통 탐색 수정이다.

## 재현과 수정

GraphicsInventory.inspect는 파일 확장자를 떼고 이름을 검사했다. dx12user.settings는 dx12user가 되어 일반 후보와 일치하지 않았고, Documents 예외도 user.settings 하나였다. 기존 WitcherCalibration은 dx12user.settings가 존재하면 수동 숫자 비교를 중단한다. 그 동작은 그대로 유지했다.

수정 전 RendererUserSettingsTest 두 건이 모두 실패했다. 단독 DX12 후보는 빈 목록, 세 파일을 함께 둔 경우에는 user.settings만 반환됐다.

등록된 게임 ID와 일치하는 전용 Proton prefix의 steamuser/Documents 하위 폴더에서 dx12user.settings와 dx11user.settings 두 이름을 대소문자 구분 없이 추가했다. DX11 이름은 합성 호환성 사례다. 실제 게임에서 이 파일을 생성하거나 사용한다는 근거는 없다.
추가 파일에서는 기존 그래픽 섹션과 정확히 알려진 토글의 true/false만 인정한다. 모델에는 허용된 파일명과 활성 여부 미확인 표시만 추가하며 폴더명은 제공하지 않는다. 검토 화면에서 실제 상대 경로, 키, 현재값과 제안값을 확인한다.

## 검증

호스트 JVM 통합 검사 48건 통과. INTEGRATION_BUNDLE_REVIEW.md의 기존 46건과 RendererUserSettingsTest 2건이다.
합성 원본과 고정 모델 응답으로 다음을 확인했다.

- 선택한 DX12 파일의 Bloom 한 값만 변경하고 나머지 두 파일 및 BOM·CRLF를 보존했다. 승인 전 변경이 없고 원복 바이트가 일치했다.
- 다른 ID, 설치 폴더, Documents 직속, AppData, 저장 폴더, 링크, 중복 키, 임의 접두사, 숫자와 알 수 없는 키는 후보에서 제외했다. 검토 뒤 파일 변경도 거부했다.

UniversalGraphicsFlowTest에 DX12 추천·검토·적용·원복 화면 검사를 추가했으나 Android 빌드는 실행하지 않았다. 실제 게임 설정 샘플, 활성 렌더러, 모델 응답, 실기 적용과 FPS 변화는 미확인이다.
