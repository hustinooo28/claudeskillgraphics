"""Synthesises Bitz's UI sounds (soft, short, original) into app/src/main/res/raw/*.wav."""
import math, random, struct, wave, os, sys

SR = 44100
OUT = sys.argv[1] if len(sys.argv) > 1 else "app/src/main/res/raw"

def write(name, samples, gain=0.5):
    peak = max(1e-9, max(abs(s) for s in samples))
    with wave.open(os.path.join(OUT, name + ".wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(SR)
        w.writeframes(b"".join(struct.pack("<h", int(max(-1, min(1, s / peak * gain)) * 32767)) for s in samples))

def env(t, attack, decay):
    return (t / attack if t < attack else math.exp(-(t - attack) / decay))

def tone(dur, parts, attack=0.002, decay=0.05, sweep=None):
    n = int(SR * dur); out = []; ph = [0.0] * len(parts)
    for i in range(n):
        t = i / SR; s = 0.0
        for k, (f, a) in enumerate(parts):
            freq = f * (sweep(t / dur) if sweep else 1.0)
            ph[k] += 2 * math.pi * freq / SR
            s += a * math.sin(ph[k])
        out.append(s * env(t, attack, decay))
    # 3 ms fade-out to avoid clicks
    for i in range(min(n, int(SR * 0.003))):
        out[-1 - i] *= i / (SR * 0.003)
    return out

def mix(*tracks):
    n = max(len(t) for t, _ in tracks); out = [0.0] * n
    for t, off in tracks:
        o = int(off * SR)
        for i, v in enumerate(t):
            if o + i < n: out[o + i] += v
    return out

# soft key tap
# write("sfx_tap", tone(0.045, [(1650, 1.0), (3300, 0.25)], decay=0.010), 0.32)  # replaced by a supplied recording (see licenses/SOUNDS.md)
# toggle / segment select
# write("sfx_select", tone(0.07, [(1046, 1.0), (2093, 0.3)], decay=0.018), 0.36)  # replaced by a supplied recording (see licenses/SOUNDS.md)
# pop: menu / sheet opens (upward glide)
write("sfx_pop", tone(0.11, [(520, 1.0), (1040, 0.2)], attack=0.004, decay=0.035, sweep=lambda x: 1 + 0.9 * x), 0.45)
# close: downward glide
write("sfx_close", tone(0.10, [(880, 1.0)], attack=0.003, decay=0.03, sweep=lambda x: 1 - 0.45 * x), 0.34)
# success: two-note chime
a = tone(0.35, [(1318.5, 1.0), (2637, 0.18)], decay=0.10)
b = tone(0.45, [(1975.5, 1.0), (3951, 0.12)], decay=0.14)
# write("sfx_success", mix((a, 0), (b + [0.0] * 0, 0.085)), 0.5)  # replaced by a supplied recording (see licenses/SOUNDS.md)
# coin: metallic clink (inharmonic partials) for payments & savings
c1 = tone(0.5, [(2730, 1.0), (4120, 0.6), (6380, 0.35), (8900, 0.15)], attack=0.001, decay=0.09)
c2 = tone(0.4, [(3010, 0.7), (4560, 0.4), (7020, 0.2)], attack=0.001, decay=0.07)
# write("sfx_coin", mix((c1, 0), (c2, 0.07)), 0.5)  # replaced by a supplied recording (see licenses/SOUNDS.md)
# soft error
write("sfx_error", mix((tone(0.16, [(233, 1.0), (466, 0.3)], decay=0.05), 0), (tone(0.16, [(220, 1.0)], decay=0.05), 0.09)), 0.5)
print("ok")
