# Multi-engine AI tools

Registry covers 28 named engine/framework families plus generic archive fallback. Path evidence is ranked, not a definitive identification. identify_asset_format reads up to 64 bytes from a safe in-root file and checks known signatures. Godot PCK, Valve VPK, Bethesda BSA/BA2 provide bounded header facts, not directory extraction. Existing UnityFS and Unreal LocRes structural inspectors remain separate. ZIP-compatible PK3/PK4/LOVE packages can use the existing bounded archive language scan, without rewriting packages. Common unencrypted properties, JSON, XML, CSV and newly supported simple TSV localization use the existing review/backup/apply flow. An unknown engine can still use common tools. No new engine-specific archive writer, script execution, encryption bypass, or universal game support.

References for header fields:
- https://reverseengineering.wiki/index.php/Format:Godot_PCK
- https://reverseengineering.wiki/index.php/Format:VPK_(Valve_package)
- https://baddogskyrim.github.io/BethesdaLibrary/file-formats/archives/

Validation: exact EngineRegistry.kt Git blob 00456df613417883f3d497c01f5b5b7367f50760 independently compiled with kotlinc; 26 assertions passed for path evidence, ranking, unknown fallback, Godot/VPK/BA2 headers and bounds. The harness uses a minimal GameAgent stub; filesystem integration is not covered. Added two registry JUnit methods and one TSV JUnit method; updated prior engine-label regression. Full Gradle build, TSV regression execution, actual game assets and real model tool selection remain unverified. No APK published. Existing main and release branch unchanged.
