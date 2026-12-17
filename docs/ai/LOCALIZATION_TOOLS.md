# AI localization tools — development status

- Added bounded nested JSON string discovery, stable path-derived translation IDs and readable paths in the patch editor.
- Non-string JSON data, empty/escaped/whitespace-sensitive strings and unrelated bytes are preserved. Only simple ASCII object keys, object roots, depth <=24, <=16,000 nodes, <=2,048 rows and <=262,144 characters are supported. Array positions are used in stable IDs; source fingerprints prevent reuse after text changes. User must review candidate strings; the parser does not distinguish all internal identifiers from dialogue.
- Added inspect_language_table agent tool returning candidate counts without passing raw strings to the agent. Translation proposals now preflight the supported parser before opening the review UI. Existing preview, approval, backup and restore flow is retained.
- Added two JUnit regression methods for nested translation, project round-trip, stale rows, malformed input and unsafe replacement.
- Isolated Kotlin compile and 14 assertions passed using copied parser/LanguageTable source and a reduced KoreanProperties test harness (same digest and validation logic; properties parsing and Android UI excluded). Full Gradle, actual model tool selection and Android/game integration tests have not been run.
- No APK published. Unity/Unreal encrypted or packaged assets and font replacement are not implemented by this change. Models and updater are not changed in this branch's new commits.
