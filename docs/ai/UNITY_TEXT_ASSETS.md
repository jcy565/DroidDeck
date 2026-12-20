# Offline Unity TextAsset patching

When no loose language table is available, 한패 만들기 checks up to four eligible .assets paths with a combined 16 MiB read budget. It looks for an indexed Unity SerializedFile TextAsset (class 49) named localizedText_en or localizedText_en.json, including supported English locale suffixes. Select the source in 압축 언어 표 and review the proposed lines before approval. 변경 복원 uses the stored container backup.

UnityHanpaTest uses synthetic little-endian SerializedFile v17 metadata, a JSON items array with key/value entries and an opaque second object. It exercises placeholder order, object relocation and byte-exact restoration. This is native container parsing, distinct from loose JSON import. The test establishes no compatibility with any particular commercial title. Unknown binary layouts, protected assets and executable payloads are outside this adapter. No decryption or runtime injection is provided.
