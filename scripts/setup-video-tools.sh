#!/usr/bin/env bash
# Install the command-line tools the video skills use. Safe to run again. Cloud sessions start clean, so run it once per session.
#   bash scripts/setup-video-tools.sh
set -euo pipefail
have() { command -v "$1" >/dev/null 2>&1; }
SUDO=""; [ "$(id -u)" = 0 ] || SUDO="sudo"

if ! have ffmpeg || ! have tesseract; then
  if have brew; then brew install ffmpeg tesseract
  elif have apt-get; then $SUDO apt-get update -q && $SUDO apt-get install -y -q ffmpeg tesseract-ocr
  else echo "Install ffmpeg and tesseract yourself, then run this again." >&2; exit 1; fi
fi
have uv || python3 -m pip install -q uv

uv tool install -q "yt-dlp[default]"
if [ "$(uname -s)" = Linux ]; then   # CPU build of torch: skips several GB of CUDA libraries
  uv tool install -q --python 3.12 openai-whisper --index https://download.pytorch.org/whl/cpu --index-strategy unsafe-best-match
else
  uv tool install -q --python 3.12 openai-whisper
fi
python3 -m pip install -q numpy opencv-python-headless google-genai pillow   # ghost-editor
python3 -m pip install -q "earshot[listen] @ git+https://github.com/Leonxlnx/earshot"

echo "ffmpeg  $(ffmpeg -version | head -1 | cut -d' ' -f3)"
echo "yt-dlp  $(yt-dlp --version)"
echo "whisper $(command -v whisper)"
echo "$(earshot --version)"
