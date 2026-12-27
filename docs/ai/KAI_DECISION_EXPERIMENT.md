# Offline decision-model qualification (experimental, not shipped)

Date: 2026-12-27. Baseline source: 99139ab11156c946bc1af6dc1d7181515db47b3e.

Model: [Decision-2.0-Kai-0.6B ONNX](https://huggingface.co/onnx-community/Decision-2.0-Kai-0.6B-ONNX/tree/13ab55013ab1828d5dea3b716ee4d6229faf3fde), Apache-2.0. Pinned revision 13ab55013ab1828d5dea3b716ee4d6229faf3fde. Original Decision 2.0 Kai source: [model card](https://huggingface.co/vllm-sr/Decision-2.0-Kai-0.6B).

The experiment runs the real quantized ONNX candidate head locally on CPU, no remote inference. The reviewed upstream segment format is used; maximum 512 tokens per experimental question, four CPU threads, no text generation. The benchmark cannot edit game files or install a model in the app.

Download the pinned tokenizer.json, onnx/model_quantized.onnx and onnx/model_quantized.onnx_data into a dedicated model directory from the revision linked above. The script verifies expected SHA-256 digests before running. In an isolated Python environment install onnxruntime==1.32.0, tokenizers==0.22.2 and numpy==2.5.5; run:

```sh
python tools/experiments/benchmark_graphics_decision.py /path/to/model /path/to/results
```

## Results (host CPU, separate fresh sessions for each group)

- Setting categories: 12/18 matched illustrative labels; median 1.682 s/question; peak RSS 679616 KiB.
- Value choice: 6/12 matched illustrative labels; median 1.481 s/question; peak RSS 676388 KiB.
- Ordinal estimates: 5 examples, median 1.454 s/question; peak RSS 672940 KiB. Highest intended burden examples (RT and 1440p versus 720p) were predicted at level 2 and 1 respectively. These labels are design expectations, not measured performance.
- Model graph + external data: 611867535 bytes; tokenizer additionally about 11 MB. No Android or S23+ runtime, actual gameplay FPS, Android memory or inference latency verified.

The model held several known graphics settings (RTGI, shadows, reflections) and selected 1080p instead of the prescribed 720p performance target, retained high texture/shadows, and proposed a VSync change despite compatibility restrictions. This is a small hand-designed check, not a general model accuracy claim. Existing deterministic profile planner was not rerun in this host experiment; it is a better fit for the explicit rules, and actual baseline coverage/FPS must be measured in-app. **Do not integrate this model into production or load it alongside the existing LLM based on this result.** Retain strict validated settings, review and backup/restore; calibrate ranking with measured gameplay separately. The benchmark is saved for evaluating improved models or prompts without triggering a canonical APK build.
