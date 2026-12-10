"""Bitz promo soundtrack: a music bed with bars locked to the cuts, plus a sound on every move.

usage: python mix.py <synth.py dir> <out.wav>
"""
import sys
import numpy as np
import soundfile as sf

sys.path.insert(0, sys.argv[1])
import synth as S  # noqa: E402

OUT = sys.argv[2]
SR, TOTAL = S.SR, 25.2

# 120 BPM (a bar is 2 s), shifted so a bar starts on the brand impact at 2.9 s.
SHIFT = 1.1
sections = [(0, 2.9, 1), (2.9, 17.75, 2), (17.75, 19.9, 1), (19.9, 22.45, 2), (22.45, 40, 0)]
music = S.music(TOTAL + SHIFT, bpm=120, sections=[(a + SHIFT, b + SHIFT, k) for a, b, k in sections])[int(SHIFT * SR):]
music = music[: int(TOTAL * SR)]
# Fade the bed out over the end card.
fade = np.ones(len(music)); a = int(23.4 * SR); fade[a:] = np.linspace(1, 0, len(music) - a)
music *= fade

sfx = np.zeros(int(TOTAL * SR))
P = lambda x, at, g=1.0: S.place(sfx, x * g, at)  # noqa: E731
coin = lambda: S.ding((2637, 3520, 4186), 0.5, 0.35)  # noqa: E731

# 1 hook
P(S.swoosh(0.45), 0.05, 0.45)
for i in range(5):
    P(S.pop(520 + i * 60, 0.08, 0.2), 0.1 + i * 0.12)
P(S.riser(1.0), 1.0, 0.5)
P(S.whoosh(0.55), 1.8, 0.8)
# 2 brand: coin falls, lands, the icon pops, letters, tagline
P(S.whoosh(0.5, up=False), 2.3, 0.45)
P(coin(), 2.8)
P(S.pop(900, 0.1, 0.5), 2.8)
P(S.impact(1.6, 0.75), 2.9)
P(S.shimmer(1.4, 0.3), 3.0, 0.8)
for i in range(4):
    P(S.pop(620 + i * 110, 0.08, 0.3), 3.05 + i / 14)
P(S.swoosh(0.35), 3.5, 0.3)
P(S.swoosh(0.5), 4.35, 0.6)
# 3 home: phone rises, two coins drop into the jar
P(S.whoosh(0.7, up=True), 4.8, 0.6)
P(S.swoosh(0.35), 5.0, 0.3)
P(coin(), 6.45, 0.8)
P(coin(), 6.7, 0.7)
P(S.whoosh(0.45), 6.95, 0.7)
# 4 record: phone in, three taps
P(S.whoosh(0.6, up=True), 7.35, 0.6)
P(S.swoosh(0.35), 7.5, 0.3)
for at in (8.4, 8.75):
    P(S.click(0.4), at); P(S.tick(0.2), at + 0.01)
P(S.click(0.45), 9.15); P(S.pop(760, 0.1, 0.35), 9.18)
P(S.whoosh(0.45), 9.5, 0.7)
# 5 safe to spend
P(S.swoosh(0.35), 10.0, 0.3)
P(S.pop(520, 0.12, 0.5), 10.4)
P(S.ding((1318.5, 1975.5), 0.9, 0.22), 10.6)
P(S.whoosh(0.4), 11.95, 0.7)
# 6 plans
P(S.swoosh(0.35), 12.45, 0.3)
P(S.pop(560, 0.12, 0.5), 12.85)
P(S.pop(700, 0.12, 0.5), 13.15)
P(S.whoosh(0.5), 14.45, 0.8)
# 7 streak + ranks: four medals, then the piggy bank
P(S.swoosh(0.35), 14.95, 0.3)
for k, f in enumerate((520, 660, 800, 990)):
    P(S.pop(f, 0.12, 0.45), 15.4 + k * 0.17)
P(S.ding((1760, 2637), 0.8, 0.25), 15.95)
P(S.swoosh(0.4), 16.45, 0.4)
P(S.pop(880, 0.12, 0.5), 16.65)
P(coin(), 16.75, 0.8)
P(S.shimmer(1.0, 0.3), 16.8, 0.8)
# 8 dark: hard cut, three ticks
P(S.impact(1.0, 0.55), 17.75)
for k in range(3):
    P(S.pop(600 + k * 140, 0.1, 0.4), 17.97 + k * 0.42)
    P(S.click(0.3), 17.95 + k * 0.42)
P(S.riser(0.9), 19.0, 0.5)
# 9 CTA
P(S.whoosh(0.5, up=True), 19.85, 0.6)
P(S.swoosh(0.35), 19.95, 0.3)
P(S.pop(640, 0.12, 0.5), 20.75)
P(S.click(0.45), 21.55)
P(S.whoosh(0.45), 21.95, 0.8)
# 10 end
P(S.impact(1.8, 0.7), 22.48)
P(S.shimmer(1.6, 0.3), 22.6, 0.8)
for i in range(4):
    P(S.pop(700 + i * 110, 0.08, 0.3), 22.65 + i / 14)
P(S.ding((1568, 2093), 0.9, 0.22), 23.15)

mix = music * 0.42 + sfx * 0.6
mix = np.tanh(mix * 1.1) / np.tanh(1.1)
mix = mix / max(np.max(np.abs(mix)), 1e-9) * 0.95
sf.write(OUT, np.stack([mix, mix], axis=1), SR, subtype='PCM_16')
print('wrote', OUT, f'{len(mix) / SR:.2f}s')
