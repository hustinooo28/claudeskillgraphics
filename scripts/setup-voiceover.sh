#!/usr/bin/env bash
# Install VoxCPM2 (Apache-2.0 text-to-speech) in its own environment, for scripts/voiceover.py. Runs on a CPU, about 10x slower than real time.
#   bash scripts/setup-voiceover.sh
set -euo pipefail
command -v uv >/dev/null 2>&1 || python3 -m pip install -q uv
V="$HOME/.local/share/voxcpm"
[ -x "$V/bin/python" ] || uv venv -q --python 3.12 "$V"
# torch is pinned: voxcpm uses torch.jit.script, which newer versions removed
INDEX=(); [ "$(uname -s)" = Linux ] && INDEX=(--extra-index-url https://download.pytorch.org/whl/cpu --index-strategy unsafe-best-match)
uv pip install -q --python "$V/bin/python" "voxcpm>=2.0.3" torch==2.8.0 torchaudio==2.8.0 "${INDEX[@]}"
"$V/bin/python" -c "from huggingface_hub import snapshot_download as d; print(d('openbmb/VoxCPM2'))"
