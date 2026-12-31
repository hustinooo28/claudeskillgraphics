#!/usr/bin/env python3
"""Turn a screenplay into a mixed audio film: voices, sound effects, ambience. Needs numpy and ffmpeg.

  python3 film.py script.txt --cast JUAN=Algieba --cast THEA=Sulafat --cast DANIEL=Puck \\
      --cast NARRATOR=Charon -o film.mp3
"""
import argparse, base64, difflib, hashlib, json, re, subprocess, sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

import agent as A

R = A.RATE
WOMEN = {v for v, (_, about) in A.VOICES.items() if re.search("woman|Filipina", about)}
rng = np.random.default_rng(7)
CALL = re.compile(r"APARTMENT - NIGHT|ANG TAWAG")  # rain here, the airport on the other end of the line
TOLD = re.compile(r"narrating|narration|storytelling")
HUSHED = re.compile(r"whisper\w*|barely audible|quietly", re.I)


def packs(segments, limit=600):
    """Lines are recorded out of story order: each request holds two speakers and whole scenes."""
    scenes = {}
    for i, s in enumerate(segments):
        scenes.setdefault(s["scene"], []).append(i)
    narration = {i for i, s in enumerate(segments) if s["speaker"] == "Narrator" or TOLD.search(s["style"])}
    out, told = [], sorted(narration, key=lambda i: (segments[i]["speaker"], i))
    while told:  # narration is recorded on its own, in as few requests as possible, to keep one voice
        n = next((k for k in range(1, len(told)) if sum(len(segments[i]["text"]) for i in told[:k + 1]) > 2500
                  or segments[told[k]]["speaker"] != segments[told[0]]["speaker"]), len(told))
        out.append({"ids": told[:n], "who": {"", "narration"}, "size": 0})
        told = told[n:]
    for ids in scenes.values():
        ids = [i for i in ids if i not in narration]
        if not ids:
            continue
        names = list(dict.fromkeys(segments[i]["speaker"] for i in ids))
        groups = [ids] if len(names) <= 2 else [
            [i for i in ids if segments[i]["speaker"] in names[:2]],
            [i for i in ids if segments[i]["speaker"] not in names[:2]]]
        if len(groups) == 1 and len(names) == 2 and not any(set(names) == p["who"] for p in out):
            # both actors already have a take elsewhere: join those instead of opening a new one
            if all(any(n in p["who"] and len(p["who"]) == 2 and p["size"] < limit * .9 and "narration" not in p["who"]
                       for p in out) for n in names):
                groups = [[i for i in ids if segments[i]["speaker"] == n] for n in names]
        for g in groups:
            who = {segments[i]["speaker"] for i in g}
            size = sum(len(segments[i]["text"]) for i in g)
            for p in out:
                if len(p["who"] | who) <= 2 and p["size"] + size <= limit:
                    p["ids"] += g
                    p["who"] |= who
                    p["size"] += size
                    break
            else:
                out.append({"ids": list(g), "who": who, "size": size})
    return [p["ids"] for p in out]


# ---------- sound ----------
def band(x, lo, hi):
    f = np.fft.rfft(x)
    hz = np.fft.rfftfreq(len(x), 1 / R)
    f *= 1 / (1 + (lo / np.maximum(hz, 1)) ** 4) / (1 + (hz / hi) ** 4)
    return np.fft.irfft(f, len(x))


def noise(sec, lo, hi):
    x = band(rng.standard_normal(int(sec * R)), lo, hi)
    return x / (np.std(x) + 1e-9)


def tone(sec, *freqs):
    t = np.arange(int(sec * R)) / R
    return sum(np.sin(2 * np.pi * f * t) for f in freqs) / len(freqs)


def fade(x, a, b):
    x, a, b = x.copy(), min(int(a * R), len(x)), min(int(b * R), len(x))
    if a:
        x[:a] *= np.linspace(0, 1, a)
    if b:
        x[-b:] *= np.linspace(1, 0, b)
    return x


def room(x, sec, wet):
    n = int(sec * R)
    tail = rng.standard_normal(n) * np.exp(-6 * np.arange(n) / n)
    tail = band(tail, 200, 4000)
    size = len(x) + n
    y = np.fft.irfft(np.fft.rfft(x, size) * np.fft.rfft(tail / np.sqrt(np.sum(tail ** 2)), size), size)
    y[:len(x)] += x * (1 - wet) / max(wet, 1e-6)
    return y * wet


def add(buf, x, at):
    at = int(at)
    if at < 0:
        x, at = x[-at:], 0
    if at < len(buf):
        x = x[:len(buf) - at]
        buf[at:at + len(x)] += x


def shutter():
    out = np.zeros(int(.35 * R))
    for at, g, d in ((0, 1, .012), (.018, .5, .02), (.105, .8, .014), (.125, .4, .03)):
        n = noise(.09, 900, 9000) * np.exp(-np.arange(int(.09 * R)) / R / d) * g
        add(out, n, at * R)
        add(out, tone(.05, 170) * np.exp(-np.arange(int(.05 * R)) / R / .012) * g * 1.3, at * R)
    return out * .11


def ringing():
    ring = np.concatenate([fade(tone(.4, 440, 480), .01, .02), np.zeros(int(.2 * R))] * 2 + [np.zeros(int(.9 * R))])
    return band(np.tile(ring, 2), 350, 3000) * .13


def hangup():
    return np.concatenate([np.zeros(int(.25 * R))] + [fade(tone(.28, 425), .01, .01), np.zeros(int(.25 * R))] * 3) * .1


def chime():
    out = np.zeros(int(3.2 * R))
    for i, f in enumerate((784, 659, 523)):
        t = np.arange(int(1.6 * R)) / R
        add(out, (np.sin(2 * np.pi * f * t) + .3 * np.sin(4 * np.pi * f * t)) * np.exp(-t * 2.6), i * .42 * R)
    return room(out, 1.8, .5) * .09


def crowd(sec, voices, count):
    """Walla made from the recorded voices, reversed, so no word can be made out."""
    out = np.zeros(int(sec * R))
    for _ in range(max(1, int(count * sec / 3))):
        v = voices[rng.integers(len(voices))][::-1]
        speed = rng.uniform(.82, 1.2)
        v = np.interp(np.arange(0, len(v) - 1, speed), np.arange(len(v)), v)
        add(out, v * rng.uniform(.3, 1), rng.uniform(-.5, sec) * R if sec > 1 else 0)
    out = band(room(out, 1.4, .8)[:len(out)], 180, 2200)
    return out / (np.std(out) + 1e-9)


def steps(sec, every, level):
    out, at = np.zeros(int(sec * R)), .4
    while at < sec:
        add(out, noise(.07, 90, 900) * np.exp(-np.arange(int(.07 * R)) / R / .018) * rng.uniform(.4, 1), at * R)
        at += every * rng.uniform(.85, 1.2)
    return room(out, .9, .4)[:len(out)] * level


def ambience(name, sec, voices):
    """Background for a scene, chosen from its heading."""
    n, h = int(sec * R), name.upper()
    t = np.arange(n) / R
    if "STREET" in h or "KALYE" in h:
        out = noise(sec, 60, 700) * .008 + crowd(sec, voices, 3) * .004
        at = .3
        while at < sec:  # a jeepney goes by
            d = rng.uniform(5, 7)
            k = np.arange(int(d * R)) / R
            f = 62 * rng.uniform(.85, 1.15) * (1.05 - .1 / (1 + np.exp(-(k - d / 2) * 3)))
            ph = 2 * np.pi * np.cumsum(f) / R
            eng = sum(np.sin(ph * m) / m ** .8 for m in range(1, 9)) * (1 + .4 * np.sin(ph / 2))
            add(out, band(eng, 50, 900) * np.exp(-((k - d / 2) / (d / 5)) ** 2) * .022, at * R)
            at += d * rng.uniform(.9, 1.5)
        return out
    if "AIRPORT" in h:
        out = crowd(sec, voices, 6) * .010 + noise(sec, 60, 350) * .005 + steps(sec, .55, .02)
        add(out, chime() * .5, .2 * R)
        return out
    if "RESTAURANT" in h:
        out = noise(sec, 80, 500) * .003
        busy = min(sec, 4.0)
        b = crowd(busy, voices, 7) * .012
        for _ in range(9):
            f, k = rng.uniform(2200, 4800), np.arange(int(.25 * R)) / R
            add(b, (np.sin(2 * np.pi * f * k) + .5 * np.sin(2 * np.pi * f * 1.51 * k)) * np.exp(-k * 28) * .03,
                rng.uniform(0, busy - .3) * R)
        add(out, fade(b, .3, 1.5), 0)
        return out
    if CALL.search(h):
        out = noise(sec, 700, 8000) * .007 * (1 + .15 * np.sin(2 * np.pi * .13 * t)) + noise(sec, 80, 400) * .003
        for _ in range(int(sec * 14)):
            k = np.arange(int(.012 * R)) / R
            add(out, np.sin(2 * np.pi * rng.uniform(1200, 4200) * k) * np.exp(-k * 400) * rng.uniform(.005, .02),
                rng.uniform(0, sec) * R)
        return out
    if "CHURCH" in h or "SIMBAHAN" in h:
        chords = [(131, 196, 262, 330), (110, 220, 262, 330), (87, 175, 262, 349), (98, 196, 247, 294)]
        out = np.zeros(n)
        for i in range(int(sec / 4) + 1):
            c = sum(tone(4.8, f, 2 * f) / (1 + j * .3) for j, f in enumerate(chords[i % 4]))
            add(out, fade(c, 1.2, 1.4) * .012, i * 4 * R)
        return room(out, 2.2, .5)[:n] + noise(sec, 60, 300) * .002
    if "VENUE" in h:
        return crowd(sec, voices, 4) * .006 + noise(sec, 80, 400) * .003
    return noise(sec, 70, 400) * .003


def pitches(x):
    """Pitch in Hz of every 20 ms frame, 0 where there is no voice (silence or whisper)."""
    out = np.zeros(len(x) // 480 + 1)
    for i in range(0, len(x) - 960, 480):
        w = x[i:i + 960]
        if np.sqrt(np.mean(w ** 2)) > .012:
            w = w - w.mean()
            f = np.abs(np.fft.rfft(w, 2048)) ** 2
            ac = np.fft.irfft(f)[:344]
            lag = 60 + np.argmax(ac[60:])
            if ac[lag] > .45 * ac[0]:
                out[i // 480] = R / lag
    return out


def whispered(x):
    """True if most of a line has no pitch."""
    active = sum(np.sqrt(np.mean(x[i:i + 960] ** 2)) > .012 for i in range(0, len(x) - 960, 480))
    return active > 10 and np.count_nonzero(pitches(x)) < .4 * active


def line_times(pcm, turns):
    """Ask a listening model roughly when each line starts, in seconds. [] if it cannot say."""
    mp3 = subprocess.run(["ffmpeg", "-v", "error", "-i", "-", "-ar", "16000", "-b:a", "48k", "-f", "mp3", "-"],
                         input=A.wav(pcm), capture_output=True, check=True).stdout
    script = "\n".join(f"{i}. {t['speaker']}: {re.sub('<[^>]*>', '', t['text'])}" for i, t in enumerate(turns))
    file = A.CACHE / (hashlib.sha256(pcm + script.encode()).hexdigest()[:24] + ".json")
    if file.exists():
        return json.loads(file.read_text())
    try:
        got = A.ask_director({"contents": [{"parts": [
            {"inlineData": {"mimeType": "audio/mp3", "data": base64.b64encode(mp3).decode()}},
            {"text": f"The recording is {len(pcm) / 2 / R:.1f} seconds long and contains these lines in order. For every "
                     f"line give the start time in seconds, or -1 if it is not spoken.\n\n{script}"}]}],
            "generationConfig": {"responseMimeType": "application/json", "responseSchema": {
                "type": "ARRAY", "items": {"type": "OBJECT", "required": ["line", "start"], "properties": {
                    "line": {"type": "INTEGER"}, "start": {"type": "NUMBER"}}}}}})
        times = [-1.0] * len(turns)
        for g in got:
            if 0 <= g["line"] < len(turns):
                times[g["line"]] = g["start"]
    except (A.AgentError, KeyError, TypeError):
        return []
    file.write_text(json.dumps(times))
    return times


# The transcriber sometimes writes a short Tagalog word in another alphabet.
SCRIPTS = {"हिंदी": "hindi", "पा": "pa", "아이돌": "idol", "מוקדמה אני דול": "huwag naman idol", "はい": "hi",
           "이사": "isa", "사": "sa", "de la loi": "dalawa", "de loi": "dalawa", "안녕": "ano"}


def split_by_words(pcm, turns):
    """Find each line by what is said: transcribe every phrase, then match phrases to the script."""
    x = np.frombuffer(pcm, "<i2").astype(np.int32)
    n = len(x) // 240
    loud = np.abs(x[:n * 240].reshape(n, 240)).max(1) >= 180
    on = np.flatnonzero(loud)
    cut = np.flatnonzero(np.diff(on) > 14)  # silences over 0.14 s
    phrases = [(b * 240, (e + 1) * 240) for b, e in zip(np.r_[on[0], on[cut + 1]], np.r_[on[cut], on[-1]]) if e - b > 5]
    pad = np.zeros(2400, "<i2").tobytes()
    clips = [pad + pcm[b * 2:e * 2] + pad for b, e in phrases]
    try:
        with ThreadPoolExecutor(6) as pool:
            said = list(pool.map(A.transcribe, clips))
    except A.AgentError:  # out of quota: many clips per request, less exact
        said = A.transcribe_many(clips)
    for heard, plain in SCRIPTS.items():
        said = [t.replace(heard, plain) for t in said]
    said = ["".join(A.words(t)) for t in said]
    want = ["".join(A.words(t["text"])) for t in turns]
    script, heard = "".join(want), "".join(said)
    if len(heard) < .6 * len(script):
        return None
    # Edit distance between the script and what was heard gives the place of every line change.
    H = np.frombuffer(heard.encode("utf-32-le"), "<u4")
    cost = np.zeros((len(script) + 1, len(heard) + 1), "f4")
    cost[0] = np.arange(len(heard) + 1)
    ramp = np.arange(len(heard) + 1, dtype="f4")
    for i, ch in enumerate(script, 1):
        row = np.empty(len(heard) + 1, "f4")
        row[0] = i
        row[1:] = np.minimum(cost[i - 1, :-1] + 1.2 * (H != ord(ch)), cost[i - 1, 1:] + 1)
        cost[i] = np.minimum.accumulate(row - ramp) + ramp
    place, j = np.zeros(len(script) + 1, int), len(heard)
    for i in range(len(script), 0, -1):
        place[i] = j
        while j and cost[i, j] >= cost[i, j - 1] + 1 - 1e-3:
            j -= 1
        if j and cost[i, j] >= cost[i - 1, j - 1] + 1.2 * (heard[j - 1] != script[i - 1]) - 1e-3:
            j -= 1
    ends = np.cumsum([len(t) for t in said])  # characters heard by the end of each phrase
    energy = np.convolve(np.abs(x).astype(float), np.ones(960) / 960, "same")
    # Each line change can fall on a silence or inside a phrase. Choose them all together, so
    # that every line also gets a believable length.
    options, at = [[(0.0, phrases[0][0], phrases[0][0])]], 0
    for n, line in enumerate(want[:-1]):
        at += len(line)
        c = place[at]
        near = [(.6 * abs(int(ends[k]) - c), phrases[k][1], phrases[k + 1][0])
                for k in range(len(phrases) - 1) if abs(int(ends[k]) - c) <= 9]
        k = min(int(np.searchsorted(ends, c)), len(phrases) - 1)
        b, e = phrases[k]
        mid = b + (e - b) * (c - (ends[k] - len(said[k]))) / max(len(said[k]), 1)
        lo, hi = int(max(b, mid - .3 * R)), int(min(e, mid + .3 * R))
        if hi > lo:
            q = lo + int(np.argmin(energy[lo:hi]))
            near.append((2.5, q, q))
        options.append(near)
    options.append([(0.0, phrases[-1][1], phrases[-1][1])])
    total, back = [[0.0]], []
    for n, line in enumerate(want):
        row, link = [], []
        for price, stop, _ in options[n + 1]:
            ranked = []
            for m, (_, _, start) in enumerate(options[n]):
                length = (stop - start) / R
                least = .16 + .035 * len(line)
                ranked.append((total[-1][m] + price + (0 if length >= least else 1e3 if length <= .1
                                                       else 25 * (least - length)), m))
            got = min(ranked, default=(1e9, 0))
            row.append(got[0])
            link.append(got[1])
        total.append(row)
        back.append(link)
    if not total[-1] or total[-1][0] >= 1e3:
        return None
    edges, m = [], 0
    for n in range(len(want), 0, -1):
        prev = back[n - 1][m]
        edges[:0] = [options[n - 1][prev][2], options[n][m][1]]
        m = prev
    spans = [(int(b), int(e)) for b, e in zip(edges[::2], edges[1::2])]
    at = 0
    for t, line, (b, e) in zip(turns, want, spans):
        got = heard[place[at]:place[at + len(line)]]
        at += len(line)
        score = difflib.SequenceMatcher(None, line, got, False).ratio()
        if score < .7 or e - b < .15 * R:
            print(f"check {t['speaker']} {score:.0%} {(e - b) / R:.1f}s: {t['text']!r} heard as {got!r}")
    return spans if all(e > b for b, e in spans) else None


def lift(x, ratio):
    """Raise or lower a voice without changing who it sounds like."""
    raw = subprocess.run(["ffmpeg", "-v", "error", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-af",
                          f"rubberband=pitch={ratio}:formant=preserved", "-f", "f32le", "-"],
                         input=x.astype("<f4").tobytes(), capture_output=True, check=True).stdout
    return np.frombuffer(raw, "<f4").astype(float)


# ---------- assembly ----------
def level(x, style):
    """Bring every line to a comparable loudness so soft lines stay clear."""
    f = x[:len(x) // 480 * 480].reshape(-1, 480)
    rms = np.sqrt((f ** 2).mean(1))
    voiced = rms[rms > max(rms.max() * .12, .002)]
    if not len(voiced):
        return x
    gain = (.105 / np.sqrt((voiced ** 2).mean())) ** .85
    if re.search("shout|angry", style):
        gain *= 1.3
    elif HUSHED.search(style) or re.search("soft|quiet", style):
        gain *= .85
    return np.tanh(x * min(gain, 8) * 1.05) / 1.05


def assemble(segments, clips):
    walla = [c for c in clips if len(c) > R]
    timeline, scenes, at, prev = [], [], 1.2, None
    for s, clip in zip(segments, clips):
        style = s["raw_style"]
        cues = s.get("before", [])
        if s["scene"] != prev:
            if prev is not None:
                at += 1.0
                scenes[-1][2] = at
                at += .3
            scenes.append([s["scene"], max(0, at - 1.0), None])
            at += 1.3 if prev is not None else .3
            prev = s["scene"]
        else:  # beats and stage actions
            at += wait
        for cue in cues:
            up = cue.upper()
            sound = (shutter() if "SHUTTER" in up and up.startswith("SFX") else ringing() if "RINGING" in up else
                     hangup() if "DISCONNECT" in up else chime() if up.startswith("SFX") and "ANNOUNCE" in up else None)
            if sound is not None:
                timeline.append((at + .12, sound, "fx"))
                at += .12 + len(sound) / R + .25
        timeline.append((at, clip, "phone" if s["phone"] else "voice"))
        cut_off = s["text"].rstrip().endswith(("—", "pero...", "sa..."))
        at += len(clip) / R + (.02 if cut_off else .30 if not TOLD.search(style) else .7)
        wait = s["pause_ms"] / 1000
    for cue in segments[-1].get("after", []):
        up = cue.upper()
        if up.startswith("SFX"):
            timeline.append((at + .4, chime() if "ANNOUNCE" in up else shutter(), "fx"))
            at += 3
    at += 3
    scenes[-1][2] = at
    mix, speech = np.zeros(int((at + .5) * R)), np.zeros(int((at + .5) * R))
    for start, x, kind in timeline:
        if kind == "phone":
            x = np.tanh(band(np.pad(x, 400), 380, 3300) * 1.7) * .8
        add(speech if kind != "fx" else mix, x, start * R)
    for name, a, b in scenes:
        bed = ambience(name, b - a, walla)
        add(mix, fade(bed, .8, 3.5 if b == at else .9), a * R)
    # The airport behind Thea is heard only down the phone line.
    calls = [(s0, len(x) / R) for s0, x, k in timeline if k == "phone"]
    for name, a, b in scenes:
        if CALL.search(name.upper()):
            inside = [c for c in calls if a <= c[0] < b]
            if inside:
                start, end = inside[0][0] - .8, inside[-1][0] + inside[-1][1]
                bed = band(crowd(end - start + 1.2, walla, 7) * .016 + steps(end - start + 1.2, .45, .02), 380, 3300)
                add(bed, band(chime(), 380, 3300) * .6, 5 * R)
                add(mix, fade(bed, .3, .1), start * R)
    return mix + speech, [(round(a, 1), n) for n, a, _ in scenes]


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("script")
    ap.add_argument("--cast", action="append", default=[], metavar="NAME=VOICE")
    ap.add_argument("--pitch", action="append", default=[], metavar="NAME=RATIO", help="lift a voice, e.g. JUAN=1.12; "
                    "NAME:NARRATION=1.2 sets their narration apart")
    ap.add_argument("--lead", metavar="NAME: LINE", help="unused line another character says before the narration; "
                    "helps when the speech model refuses a long solo recording")
    ap.add_argument("--redo", action="append", default=[], metavar="6,12,40", help="retake these lines of one character "
                    "alone, e.g. when the model read them in the wrong voice")
    ap.add_argument("--check", action="store_true", help="cut every line by transcribing it, and report doubtful ones (slower)")
    ap.add_argument("--pack", type=int, default=600, help="most characters per request; higher saves quota")
    ap.add_argument("--plan", action="store_true", help="show the recording plan without recording")
    ap.add_argument("-o", "--out", default="film.mp3")
    a = ap.parse_args()
    cast = dict(c.split("=", 1) for c in a.cast)
    plan = A.screenplay(Path(a.script).read_text(encoding="utf-8"),
                        cast.pop("NARRATOR", A.DEFAULT_VOICE), cast)
    segs = plan["segments"]
    for i, s in enumerate(segs):
        s.setdefault("scene", segs[i - 1]["scene"] if i else "")
        s["raw_style"] = s["style"]
        s["phone"] = bool(re.search("phone|voice message", s["style"])
                          or s["speaker"] not in ("JUAN", "Narrator") and "STUDIO" in s["scene"].upper())
        s["style"] = HUSHED.sub("quiet, plain, clearly spoken", s["style"])
        s["style"] = re.sub(r"\bsoft(ly)?\b", "quiet, sincere, plain", s["style"])
        s["style"] = re.sub(r"narrating|narration", "storytelling", s["style"])
        nxt = segs[i + 1].get("before", []) if i + 1 < len(segs) else []
        if any(re.match(r"They laugh", c) for c in nxt):
            s["text"] += " <laugh>"
    for s in segs:  # the person who is not JUAN is on the line in the phone scenes
        if re.search("RESTAURANT|VIDEO CALL|APARTMENT - NIGHT|ANG TAWAG", s["scene"].upper()) and s["speaker"] == "THEA" and not TOLD.search(s["style"]):
            s["phone"] = True
    groups = packs(segs, a.pack)
    print(f"{len(segs)} lines, {len(groups)} requests")
    if a.plan:
        for g in groups:
            print([f"{segs[i]['speaker']}|{segs[i]['style']}|{segs[i]['text'][:40]}" for i in g])
        return



    def take(ids):
        turns = [{"speaker": segs[i]["speaker"], "voice": plan["cast"][segs[i]["speaker"]],
                  "style": segs[i]["style"], "text": segs[i]["text"]} for i in ids]
        lead = bool(a.lead and TOLD.search(segs[ids[0]]["raw_style"]))
        if lead:
            who, line = a.lead.split(":", 1)
            turns.insert(0, {"speaker": who, "voice": plan["cast"][who], "style": "casual", "text": line.strip()})
        pcm = A.record(turns)
        x = np.frombuffer(pcm, "<i2") / 32768
        hz = pitches(x)
        mixed = len({t["voice"] in WOMEN for t in turns}) > 1
        high, low = np.cumsum(hz > 165), np.cumsum((hz > 0) & (hz < 140))

        times = line_times(pcm, turns)
        order = {id(t): n for n, t in enumerate(turns)}

        def misfit(turn, b, e):  # the wrong pitch for the speaker, or far from where the line was heard
            heard = times[order[id(turn)]] if times else -1
            late = min(abs(b / R - heard), 6) * .35 if heard >= 0 else 0
            b, e = b // 480, min(e // 480, len(hz) - 1)
            up, down = high[e] - high[b], low[e] - low[b]
            wrong = down if turn["voice"] in WOMEN else up if turn["voice"] not in WOMEN else 0
            return late + (.9 * wrong / max(up + down, 1) if mixed else 0)

        spans = None
        if a.check:
            spans = split_by_words(pcm, turns)
        spans = spans or A.split_turns(pcm, turns, misfit)
        if not spans:
            raise A.AgentError("Could not separate the lines of a take; record it again.")
        pad = int(.03 * R)
        lo = [0] + [e for _, e in spans[:-1]]
        hi = [b for b, _ in spans[1:]] + [len(x)]
        return [(i, x[max(p, b - pad):min(q, e + pad)]) for i, (b, e), p, q in list(zip([None] * lead + ids, spans, lo, hi))[lead:]]

    try:
        with ThreadPoolExecutor(3) as pool:
            redo = [[int(n) for n in r.split(",")] for r in a.redo]
            raw = dict(c for t in pool.map(take, groups + redo) for c in t)
    except A.AgentError as e:
        sys.exit(f"error: {e}")
    for i, s in enumerate(segs):
        if whispered(raw[i]):
            print(f"note: line {i} sounds whispered: {s['speaker']}: {s['text'][:60]}")
    ratios = {k: float(v) for k, v in (p.split("=", 1) for p in a.pitch)}
    for i, s in enumerate(segs):
        hz = pitches(raw[i])
        told = f"{s['speaker']}:NARRATION"
        ratio = ratios.get(told if TOLD.search(s["raw_style"]) and told in ratios else s["speaker"])
        if ratio and (not (hz > 0).any() or np.median(hz[hz > 0]) < 150):  # leave raised voices alone
            raw[i] = lift(raw[i], ratio)
    clips = [fade(level(raw[i], segs[i]["raw_style"]), .008, .02) for i in range(len(segs))]
    mix, marks = assemble(segs, clips)
    pcm = (np.clip(mix, -1, 1) * 32767).astype("<i2").tobytes()
    Path(a.out).parent.mkdir(parents=True, exist_ok=True)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "-", "-af", "loudnorm=I=-16:TP=-1.5:LRA=11", "-ar", "44100",
                    "-b:a", "192k", a.out], input=A.wav(pcm), check=True)
    for t, name in marks:
        print(f"{int(t // 60)}:{t % 60:04.1f}  {name}")
    print(f"{a.out}  ({len(mix) / R:.0f}s)")


if __name__ == "__main__":
    main()
