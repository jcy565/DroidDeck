#!/usr/bin/env bash
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
out=${1:?usage: stage-model.sh ASSETS_DIRECTORY}/offline-ai
mkdir -p "$out"
model=qwen2.5-0.5b-instruct-q4_k_m.gguf
source=https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/9217f5db79a29953eb74d5343926648285ec7e67
bash "$here/../packs/fetch-verified.sh" "$source/$model" \
    74a4da8c9fdbcd15bd1f6d01d621410d31c6fc00986f5eb687824e7b93d7a9db "$out/$model"
test "$(wc -c < "$out/$model" | tr -d '[:space:]')" = 491400032
curl -fsSL --retry 4 --max-time 60 "$source/LICENSE" -o "$out/Qwen-LICENSE.txt"
curl -fsSL --retry 4 --max-time 60 "https://raw.githubusercontent.com/ggml-org/llama.cpp/88405c1afe4557e6e90e078650d94d61a3a568aa/LICENSE" -o "$out/llama-LICENSE.txt"
printf '%s\n' 'Qwen2.5-0.5B-Instruct-GGUF, Apache-2.0, Qwen (Alibaba Cloud)' \
    'https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF' \
    'llama.cpp, MIT, https://github.com/ggml-org/llama.cpp' > "$out/NOTICE.txt"
