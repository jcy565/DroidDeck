# 한패 만들기 · 로컬 Unity 번들

Windows 플레이어의 [StreamingAssets](https://docs.unity3d.com/6000.0/Documentation/Manual/StreamingAssets.html), [AssetBundle 압축](https://docs.unity3d.com/6000.0/Documentation/Manual/AssetBundles-Cache.html), [TextAsset](https://docs.unity3d.com/6000.0/Documentation/Manual/TextAsset.html) 문서는 배포 위치, 무압축/LZ4와 CSV 등의 텍스트 사용 근거다. 내부 바이너리 구조나 특정 게임의 재저장 호환성을 보장하지 않는다.

별도 언어 파일이 없거나 기존 소규모 JSON 추가 검사에 해당하면 기존 .assets 검사 후 *_Data/StreamingAssets 아래 .bundle과 .unity3d도 확인한다. 언어 이름 우선 최대 4개, 기존 검사와 합쳐 입력 16 MiB까지다. 검사한 경로만 보여 주며 여러 후보 중 사용자가 선택한다. UnityFS 6–8에서 디렉터리 플래그 4인 SerializedFile의 인덱스에 등록된 class 49와 기존 언어 표 검사를 모두 통과해야 한다. 원시 리소스나 임의 문자열은 번역하지 않는다.

aa/Addressables 경로, 인접 서명·매니페스트·해시·CRC 또는 상위 표준 catalog 파일, 내부 해시, 미지원 압축 등은 자동 편집에서 제외한다. 모든 외부 무결성 검사나 사용자 정의 카탈로그를 탐지할 수는 없다. 검토에서 선택한 표의 변경과 번들 크기를 확인한다. 오프라인 싱글플레이 전용이며 승인하면 기존 거래 경로로 원본을 백업하고 무압축으로 재구성한다. 이후 변경된 파일은 덮어쓰지 않는다. 리소스 복원 검토에서 원본 전체를 되돌릴 수 있다.

UnityBundleTest 및 KoreanPatchFlowTest의 합성 자료로 검증한다. 실제 게임, 기기, 모델 번역 품질이나 런타임 로딩 성공은 별도 확인이 필요하다.
