"""Speak a line with VoxCPM2, in a voice described in words. Set up first with scripts/setup-voiceover.sh.

  ~/.local/share/voxcpm/bin/python scripts/voiceover.py out.wav "Text to say" --voice "A warm young Filipino woman, calm pace"
"""
import argparse

import soundfile as sf
import torch
from voxcpm import VoxCPM

p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
p.add_argument("out")
p.add_argument("text")
p.add_argument("--voice", default="A friendly young adult, natural conversational tone")
p.add_argument("--seed", type=int, default=7)
a = p.parse_args()

model = VoxCPM.from_pretrained("openbmb/VoxCPM2", load_denoiser=False, optimize=False)
torch.manual_seed(a.seed)
wav = model.generate(text=f"({a.voice}){a.text}", cfg_value=2.0, inference_timesteps=10)
sf.write(a.out, wav, model.tts_model.sample_rate)
print(f"{a.out}: {len(wav) / model.tts_model.sample_rate:.1f} s")
