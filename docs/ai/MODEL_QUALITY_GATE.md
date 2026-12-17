# Model quality gate — development branch

Current pinned baseline: Nanbeige4.3-3B Q6_K. Discovery reports public GGUF files up to 4 GB with pinned source revision, size, SHA-256 and reported license. Reports are not trusted catalogs; compatibility, licensing, provenance, prompt templates and host inference must be reviewed before an existing release-certificate-signed catalog can authorize downloads. See https://huggingface.co/docs/huggingface_hub/package_reference/hf_api.

Discovery workflow is proposed for Tuesday 03:40 KST; GitHub requires the workflow on the default branch for scheduled execution. No main modifications or signed catalog publication in this branch. Live discovery API and workflow execution are unverified.

On-device comparison runs the same six synthetic fixtures on each model (two translations, scalar mod, two exact tool selections including injection resistance, and brief Korean chat). Translation and mod checks are mandatory, candidate must pass all three chat/tool checks; maximum observed process RSS below 6 GB, relative RSS no more than 115% and elapsed time no more than 120% of baseline. Require quality gain, >=10% RSS reduction, or >=15% elapsed time reduction. One run per fixture, not a broad quality or repeatable speed benchmark. A failed baseline or interrupted trial blocks automatic promotion. Rejected/reverted revisions are not automatically offered again; publisher needs a higher revision.

Retain the previous verified model and support explicit rollback after file hash verification. Up to roughly 8 GB of model files plus temporary storage may be required. Game start cancels work. Current app UI initiates comparison; no continuous phone background polling. Manual fallback remains when Android kills the process. No model selected or replaced in this session.

Validation: isolated Kotlin decision logic compiled and eight assertions passed using stubs for Android and GameAgent. Added three JUnit test methods; full Gradle/Android test execution, real-model comparisons and S23+ memory/thermal tests not run. No APK published. Development only.
