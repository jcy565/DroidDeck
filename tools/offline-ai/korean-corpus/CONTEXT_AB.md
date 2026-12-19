# Local localization-key comparison

This developer-only comparison uses original Night Ferry UI text. It is not an Android app feature. The same pinned Nanbeige4.3-3B file and host runner are used for both variants; the candidate adds one localization-key hint without changing the English text, system requirements or decoding settings. Existing app placeholder checks remain unchanged. The comparison stores stdout before trimming, measured wall time, the runner's peak RSS when printed, and simple token/format diagnostics. Neither string equality with a supplied reference nor the diagnostics alone score meaning.

Generate and verify prompt hashes without running the model:

```sh
python3 -B tools/offline-ai/korean-corpus/context_ab.py --prompts-only --out /tmp/ddko-context-prompts
```

For local model execution use a host driver built from the repository's `offline_ai.cpp` and pinned llama.cpp. Its CLI must accept `<model.gguf> <prompt-file>`, emit decoded text on stdout, optionally print `PEAK_RSS=<bytes>` on stderr, and return a nonzero status on failure. The Run context is 4096 with the Nanbeige KV configuration and the app's translation-line marker. Do not substitute a network service. Provide the expected runner SHA-256 explicitly; the script independently checks the established model digest and size.

```sh
python3 -B tools/offline-ai/korean-corpus/context_ab.py \
  --runner /path/to/ai_smoke --runner-sha256 <sha256> \
  --model /path/to/model.gguf --out /tmp/ddko-context-measured
```

Every output directory must be new. Optionally select one or more known authored keys with `--case`. The runner compares two previously problematic labels, a placeholder-sensitive previously acceptable row, and a new placeholder-sensitive holdout. Baseline prompts for three Night Ferry lines must match the earlier app-produced prompt hashes. Results must be reviewed before proposing any production prompt change; six or eight samples cannot establish general translation quality. Never run the developer comparison against private or commercial game data.
