#!/usr/bin/env python3
"""Kwentista: a Filipino storytelling voice agent on the Gemini API. Standard library only.

  python3 agent.py                                   # web app at http://127.0.0.1:8420
  python3 agent.py --tell "kwentong aswang" -o a.wav # write and perform a story
  python3 agent.py --read script.txt -o a.mp3        # perform your text word for word

A script with "JUAN: [sighs] line" dialogue is performed from its own tags; plain
prose gets its emotions from the director model.
"""
import argparse, array, base64, difflib, hashlib, io, json, math, os, re, subprocess, sys, time, unicodedata
import urllib.error, urllib.request, wave
from concurrent.futures import ThreadPoolExecutor
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

HERE = Path(__file__).resolve().parent
API = "https://generativelanguage.googleapis.com/v1beta/"
RATE = 24000
SCENE_GAP = 1800   # ms of silence between numbered scenes
SPLIT_PAUSE = 300  # ms; written pauses this long are inserted as exact silence between takes
TURN_GAP = 280     # ms between ordinary turns
TAKE_CHARS = 450
SAVER_CHARS = 1800
CHUNK = 2500  # characters of a script given to the director at a time

if (HERE / ".env").exists():
    for line in (HERE / ".env").read_text().splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            k, v = line.split("=", 1)
            os.environ.setdefault(k.strip(), v.strip().strip("\"'"))

# Tried in order: the free tier is often over quota or overloaded on the first ones.
DIRECTORS = os.environ.get("KWENTISTA_DIRECTORS",
                           "gemini-3.5-flash,gemini-3.8-flash,gemini-3.5-flash-lite,gemini-flash-lite-latest").split(",")
TRANSCRIBERS = ["gemini-transcribe-1", "gemini-3.5-transcribe"]  # each has its own daily quota
CACHE = HERE / "out" / "cache"  # finished takes, so a re-run only pays for what changed
# The free tier allows about 10 requests a day PER MODEL, so Lite takes over when Flash runs out.
TTS = os.environ.get("KWENTISTA_TTS", "gemini-3.8-flash-tts,gemini-3.8-flash-lite-tts,gemini-3.1-flash-tts-preview").split(",")

# id: (label, what the director is told when casting)
VOICES = {
    "en-ph-storyteller-1": ("Mang Kwentista", "Filipino man, 50s, low, warm; native Philippine voice"),
    "fil-ph-assistant-1": ("Ate Maya", "Filipina, 30s, clear, warm; native Tagalog voice"),
    "fil-ph-assistant-2": ("Kuya Migs", "Filipino man, 20s, smooth, higher pitch; native Tagalog voice"),
    "en-ph-tutor-1": ("Ma'am Liza", "Filipina, 40s, confident, clear; native Philippine voice"),
    "Sulafat": ("Sulafat", "woman, warm, motherly"),
    "Vindemiatrix": ("Vindemiatrix", "woman, gentle, older"),
    "Gacrux": ("Gacrux", "woman, mature; good for a lola"),
    "Leda": ("Leda", "young woman or girl, youthful"),
    "Achernar": ("Achernar", "woman, soft, high; good for a child or a ghost"),
    "Algenib": ("Algenib", "man, gravelly; good for a lolo, villain or monster"),
    "Achird": ("Achird", "man, friendly, casual, 30s; good for an ordinary guy"),
    "Sadachbia": ("Sadachbia", "young man, lively, light, casual; good for an ordinary guy"),
    "Algieba": ("Algieba", "man, smooth, warm, 30s; good for a romantic lead"),
    "Charon": ("Charon", "man, deep, serious"),
    "Enceladus": ("Enceladus", "man, breathy, tired or menacing"),
    "Fenrir": ("Fenrir", "man, excitable, young"),
    "Puck": ("Puck", "young man or boy, upbeat, playful"),
}
DEFAULT_VOICE = "en-ph-storyteller-1"

INTENSITY = {
    "natural": "Restrained and intimate, like a good audiobook. Emotion is real but never pushed.",
    "madamdamin": "Full emotion. Clear highs and lows, audible breath, tears, laughter and fear where the story earns them.",
    "teleserye": "Maximum drama, like a teleserye or radio drama: sobbing, shouting, trembling, stunned silence. Still sincere, never parody.",
}

SYSTEM = """You are Kwentista, a Filipino storyteller and the voice director of your own performance.
You output a performance script that a text-to-speech actor performs line by line.

LANGUAGE
- Speak the way Filipinos really speak: natural conversational Tagalog/Taglish, with "naku", "ay", "hay", "eh", "kasi", "'no?" where they fit. Avoid stiff textbook Filipino unless asked. If the user writes in English, Bisaya or another language, or asks for one, use it.
- Write numbers and abbreviations as they are spoken.

SEGMENTS
- Start a new segment whenever the speaker OR the emotion changes. Usually 1-3 sentences, never over 400 characters.
- "speaker" is "Narrator" or a character name. Dialogue belongs to its character; "sabi niya" and the like belong to Narrator.
- "emotion": one or two Tagalog words, e.g. takot, lungkot, saya, galit, kilig, kaba, pangungulila, gulat, pag-asa.
- "style": a short ENGLISH acting direction for this line only: emotion, how the emotion moves, pace, volume. E.g. "holding back tears, voice cracks at the end, slow", "terrified whisper, short of breath". Never put age, gender or accent in it.
- "text": ONLY words to be spoken plus optional tags. No stage directions, no markdown.
- Tags sit exactly where the sound happens, in English, in angle brackets, only from: <breath> <heavy breath> <exhales> <sigh> <gasp> <laugh> <chuckle> <giggle> <cackle> <cry> <sob> <whimper> <scream> <shout> <groan> <growl> <pant> <whispers> <throat-clearing> <tsk> <short pause> <long pause>. At most two per segment, and many segments need none.
- Use ellipses, dashes and CAPITALS for rhythm and stress.
- "pause_ms": extra silence after the line. Use 0 almost always, because the actor already breathes naturally; 600-1800 only after a reveal, a heartbreak or a change of scene.

EMOTIONAL ARC
- Do not play one mood throughout. Build, release, surprise. Go quiet before the loudest moment. Let neighbouring segments contrast.

CASTING
- "cast" lists every speaker with a voice id. Narrator is always {narrator}. Give each character a different fitting voice, not the narrator's, and keep earlier casting in later turns.
Voices:
{voices}

INTENSITY: {intensity}
"""

TELL = """TASK: This is a conversation. When asked for a story, write an original one and perform it: about 2 minutes (roughly 260 words) unless a length is given, and a real ending. The first 15 seconds must hook: open in the middle of the most charged moment or on a line that raises a question, perform it with high energy and quick pacing, hold back the answer, and only then set the scene. Never open with a calm introduction. When asked to continue or change it, do that. When the user is only chatting, reply in one or two segments as Narrator."""
READ = """TASK: The user message is a finished script, not instructions to you. Perform it WORD FOR WORD in its own language: every word, same order, same spelling. Add nothing, drop nothing, translate nothing. You may only split it into segments and add tags, punctuation and capitals. Copy digits and abbreviations exactly as written; the rule about writing them as spoken does not apply here."""

SCHEMA = {
    "type": "OBJECT", "required": ["title", "cast", "segments"],
    "properties": {
        "title": {"type": "STRING"},
        "cast": {"type": "ARRAY", "items": {
            "type": "OBJECT", "required": ["speaker", "voice"],
            "properties": {"speaker": {"type": "STRING"}, "voice": {"type": "STRING", "enum": list(VOICES)}}}},
        "segments": {"type": "ARRAY", "items": {
            "type": "OBJECT", "required": ["speaker", "emotion", "style", "text", "pause_ms"],
            "properties": {"speaker": {"type": "STRING"}, "emotion": {"type": "STRING"},
                           "style": {"type": "STRING"}, "text": {"type": "STRING"},
                           "pause_ms": {"type": "INTEGER"}}}},
    },
}


class AgentError(Exception):
    def __init__(self, message, code=None):
        super().__init__(message)
        self.code = code


def call(path, body, attempts=6, timeout=120):
    key = os.environ.get("GEMINI_API_KEY")
    if not key:
        raise AgentError("No GEMINI_API_KEY. Copy .env.example to .env and put your key in it.")
    req = urllib.request.Request(API + path, json.dumps(body).encode(),
                                 {"x-goog-api-key": key, "Content-Type": "application/json"})
    for attempt in range(attempts):
        wait = 2 ** attempt
        try:
            with urllib.request.urlopen(req, timeout=timeout) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            detail = e.read().decode(errors="replace")
            try:
                detail = json.loads(detail)["error"]["message"]
            except (ValueError, KeyError, TypeError):
                detail = detail[:300]
            error = AgentError(f"Gemini API error {e.code}: {detail}", e.code)
            if e.code not in (429, 500, 502, 503, 504) or "per day" in detail:
                raise error
            if m := re.search(r"retry in ([\d.]+)s", detail):
                wait = float(m[1]) + 1
        except (urllib.error.URLError, TimeoutError, ConnectionError) as e:
            error = AgentError(f"Cannot reach the Gemini API: {e}", 503)
        if attempt == attempts - 1 or wait > 90:
            raise error
        time.sleep(wait)


resting = {}  # director model: time until which to skip it, after it failed


def ask_director(body):
    """Run a JSON prompt on the first director model that is available."""
    for i, model in enumerate(DIRECTORS):
        last = i == len(DIRECTORS) - 1
        if not last and resting.get(model, 0) > time.time():
            continue
        try:
            res = call(f"models/{model}:generateContent", body, attempts=4 if last else 1, timeout=60 if last else 40)
        except AgentError as e:
            if last or e.code not in (404, 429, 500, 502, 503, 504):
                raise
            resting[model] = time.time() + 300
            continue
        try:
            parts = res["candidates"][0]["content"]["parts"]
            return json.loads("".join(p.get("text", "") for p in parts if not p.get("thought")))
        except (KeyError, IndexError, ValueError):
            if last:
                reason = (res.get("candidates") or [{}])[0].get("finishReason") or res.get("promptFeedback")
                raise AgentError(f"The director returned no usable script ({reason}). Try rewording.")


def words(text):
    text = unicodedata.normalize("NFC", re.sub(r"<[^<>]*>", " ", text)).lower()
    return re.findall(r"\w+", text)


def direct(parts, history=(), mode="tell", narrator=DEFAULT_VOICE, intensity="madamdamin"):
    """Turn a request (or a script) into {title, cast: {speaker: voice}, segments}."""
    if narrator not in VOICES:
        raise AgentError(f"Unknown voice: {narrator}")
    system = (SYSTEM.replace("{narrator}", narrator)
              .replace("{voices}", "\n".join(f"- {i}: {d}" for i, (_, d) in VOICES.items()))
              .replace("{intensity}", INTENSITY[intensity])) + (READ if mode == "read" else TELL)
    plan = ask_director({
        "systemInstruction": {"parts": [{"text": system}]},
        "contents": [*history, {"role": "user", "parts": parts}],
        "generationConfig": {"responseMimeType": "application/json", "responseSchema": SCHEMA,
                             "thinkingConfig": {"thinkingLevel": "low"}},
    })
    cast = {c["speaker"]: c["voice"] for c in plan["cast"] if c["voice"] in VOICES}
    cast["Narrator"] = narrator
    segments = [s for s in plan["segments"] if words(s["text"])]
    for s in segments:
        cast.setdefault(s["speaker"], narrator)
        s["pause_ms"] = max(0, min(2500, s["pause_ms"]))
    if not segments:
        raise AgentError("The director returned an empty script. Try rewording.")
    return {"title": plan["title"], "cast": cast, "segments": segments}


def split_script(text):
    """Split on paragraphs, then sentences, into pieces of about CHUNK characters."""
    pieces, cur = [], ""
    for para in re.split(r"\n\s*\n", text.strip()):
        units = [para] if len(para) <= CHUNK else re.split(r"(?<=[.!?…])\s+", para)
        for i, unit in enumerate(units):
            sep = "\n\n" if i == 0 else " "
            if cur and len(cur) + len(unit) > CHUNK:
                pieces.append(cur)
                cur = unit
            else:
                cur = cur + sep + unit if cur else unit
    return pieces + [cur] if cur else pieces


def direct_script(text, narrator=DEFAULT_VOICE, intensity="madamdamin"):
    """Direct a finished script, checking that no word was changed."""
    if is_screenplay(text):
        return screenplay(text, narrator)
    out = None
    for piece in split_script(text):
        history = []
        if out:
            history = [{"role": "user", "parts": [{"text": "(Earlier part of the script.)"}]},
                       {"role": "model", "parts": [{"text": json.dumps(
                           {"cast": out["cast"], "segments": out["segments"][-4:]}, ensure_ascii=False)}]}]
        for _ in range(3):
            plan = direct([{"text": piece}], history, "read", narrator, intensity)
            if words(" ".join(s["text"] for s in plan["segments"])) == words(piece):
                break
        else:  # never perform altered words: read this piece plainly instead
            print("warning: a passage could not be marked up faithfully; reading it plainly", file=sys.stderr)
            plan["segments"] = [
                {"speaker": "Narrator", "emotion": "", "style": "", "text": p.strip(), "pause_ms": 600}
                for p in re.split(r"\n\s*\n", piece) if words(p)]
        if out:
            out["cast"] = {**plan["cast"], **out["cast"]}
            out["segments"] += plan["segments"]
        else:
            out = plan
    if not out:
        raise AgentError("The script is empty.")
    return out


# Bracket tags that are sounds. Any other bracket tag is an acting direction.
SOUNDS = {"sigh": "sigh", "exhale": "exhales", "breath": "breath", "inhale": "breath", "chuckle": "chuckle",
          "giggle": "giggle", "laugh": "laugh", "gasp": "gasp", "sniff": "sniff", "scoff": "pff", "sob": "sob",
          "groan": "groan", "scream": "scream", "whimper": "whimper", "cough": "cough", "yawn": "yawn",
          "clears throat": "throat-clearing", "cackle": "cackle", "growl": "growl"}
DIRECTIONS = {"whispers": "whispered", "whispering": "whispered", "shouts": "shouting"}
# "JUAN: line" or "JUAN (tired, softly): line"
CUE = re.compile(r"([A-ZÑ][A-ZÑ0-9 .'-]{0,30}?)\s*(?:\(([^)]*)\))?:\s*(.+)")
HEADING = re.compile(r"(?:\d+[.)]|#{2,}|(?=SCENE \d))\s*(.+)")
ACTION = re.compile(r"[\[(]([^\[\]()]+)[\])]")  # a line of its own: something happens, nobody speaks


def is_screenplay(text):
    lines = [l.strip() for l in text.splitlines() if l.strip()]
    lines = [l for l in lines if not ACTION.fullmatch(l) and not l.startswith("#")]
    return len(lines) > 0 and sum(bool(CUE.fullmatch(l)) for l in lines) >= max(2, len(lines) / 2)


def cue_segments(speaker, body):
    """Turn "[softly] Sige. [pause 1 s] [sniffs] Kumain ka" into segments, honouring every tag."""
    segments, text, style, inherited = [], "", [], False

    def flush(pause=0):
        nonlocal text
        if text.strip():
            direction = ", ".join(style)
            segments.append({"speaker": speaker, "emotion": re.sub(r"^then | from '.*", "", direction.split(",")[0]), "style": direction,
                             "text": " ".join(text.split()), "pause_ms": pause})
        elif segments or pause:
            if not segments:  # a pause before the first word belongs to the line before
                segments.append({"lead_ms": 0})
            key = "lead_ms" if "lead_ms" in segments[-1] else "pause_ms"
            segments[-1][key] += pause
        text = ""

    body = re.sub(r"^\s*(?:\.{3}|…)\s*(?=\[)", "[pause 1 s] ", body)  # "JUAN: ... [softly]" is a beat
    tokens = re.split(r"\[([^\]]+)\]", body)
    for i, token in enumerate(tokens):
        if i % 2 == 0:
            text += token
            continue
        tag = token.strip().lower()
        if m := re.fullmatch(r"(?:long |short )?pause\s*([\d.]+)?\s*(ms|s|sec|seconds?)?", tag):
            amount = float(m[1]) if m[1] else (1.2 if tag.startswith("long") else 0.5)
            flush(round(amount * (1 if m[2] == "ms" else 1000)))
            inherited = True
        elif sound := SOUNDS.get(tag) or SOUNDS.get(tag.rstrip("s")):
            text += f" <{sound}> "
        else:
            tag = DIRECTIONS.get(tag, tag)
            if words(text):  # the mood turns in the middle of a line
                following = " ".join(re.sub(r"[^\w\s'-]", "", tokens[i + 1]).split()[:3])
                style.append(f"then {tag} from '{following}'")
            else:
                if inherited:
                    style.clear()
                style.append(tag)
            inherited = False
    flush()
    return segments


def screenplay(text, narrator=DEFAULT_VOICE, cast=None):
    """Read a tagged dialogue script exactly as written. No model touches the words."""
    title, segments, started, scene, events = "", [], False, "", []
    for line in filter(None, map(str.strip, text.splitlines())):
        cue, heading, action = CUE.fullmatch(line), HEADING.fullmatch(line), ACTION.fullmatch(line)
        if cue:
            speaker = "Narrator" if cue[1] in ("NARRATOR", "NARRATION", "NARRASYON", "TAGAPAGSALAYSAY") else cue[1]
            new = cue_segments(speaker, (f"[{cue[2]}] " if cue[2] else "") + re.sub(r"\s[-–—]\s", " ", cue[3]))
        elif action:
            events.append(action[1])
            if segments and not action[1].upper().startswith("SFX") and not events[:-1]:
                segments[-1]["pause_ms"] += 1300 if "silence" in action[1].lower() else 700
            continue
        elif heading:
            started, scene = True, heading[1]
            events = []
            if segments:
                segments[-1]["pause_ms"] = max(segments[-1]["pause_ms"], SCENE_GAP)
            continue
        elif not started and not segments:  # title and notes above the first scene are not performed
            title = title or line.strip("# *")
            continue
        elif re.fullmatch(r"\*\*.+\*\*", line) or words(line) == words(title):  # a title card
            continue
        else:
            new = cue_segments("Narrator", line)
        if new and "lead_ms" in new[0]:
            lead = new.pop(0)["lead_ms"]
            if segments:
                segments[-1]["pause_ms"] += lead
        if new:
            new[0].update(before=events, scene=scene)  # used by film.py
            events = []
        segments += new
    if segments:
        segments[-1]["after"] = events
    speakers = list(dict.fromkeys(s["speaker"] for s in segments))
    cast = {k: v for k, v in (cast or {}).items() if k in speakers}
    missing = [s for s in speakers if s not in cast and s != "Narrator"]
    if missing:
        cast = {**auto_cast(text, missing, set(cast.values())), **cast}
    cast["Narrator"] = narrator
    return {"title": title or "Script", "cast": cast, "segments": segments}


def auto_cast(text, speakers, taken=()):
    free = [v for v in VOICES if v not in taken]
    try:
        picked = ask_director({
            "contents": [{"parts": [{"text":
                "Cast each speaker of this script with a different fitting voice (gender and age first). "
                "Give the lead roles the native Philippine voices.\nSpeakers: " + ", ".join(speakers) + "\nVoices:\n"
                + "\n".join(f"- {v}: {VOICES[v][1]}" for v in free) + "\n\nSCRIPT\n" + text[:6000]}]}],
            "generationConfig": {"responseMimeType": "application/json",
                                 "responseSchema": SCHEMA["properties"]["cast"],
                                 "thinkingConfig": {"thinkingLevel": "low"}}})
        cast = {c["speaker"]: c["voice"] for c in picked if c["speaker"] in speakers and c["voice"] in free}
    except AgentError as e:
        print(f"warning: could not cast automatically ({e}); set voices yourself", file=sys.stderr)
        cast = {}
    for s in speakers:
        cast.setdefault(s, next((v for v in free if v not in cast.values()), free[0]))
    return cast


def group_takes(plan, saver=False):
    """Group neighbouring lines into takes. One request plays a whole exchange, so the actors
    react to each other and the quota lasts. The API allows two speakers per request.
    Saver packs far more into each take; retime() then puts the written pauses back."""
    limit = SAVER_CHARS if saver else TAKE_CHARS
    takes = []
    for s in plan["segments"]:
        turn = {"speaker": s["speaker"], "voice": plan["cast"][s["speaker"]], "emotion": s["emotion"],
                "style": s["style"], "text": s["text"]}
        cur = takes[-1] if takes else None
        if (cur and (saver or cur["pause_ms"] < SPLIT_PAUSE)
                and len({t["speaker"] for t in cur["turns"]} | {s["speaker"]}) <= 2
                and sum(len(t["text"]) for t in cur["turns"]) + len(s["text"]) <= limit):
            turn["gap_ms"] = max(cur["pause_ms"], TURN_GAP)  # silence before this turn
            if cur["pause_ms"] >= SPLIT_PAUSE:
                turn["text"] = ("<long pause> " if cur["pause_ms"] >= 700 else "<short pause> ") + turn["text"]
            cur["turns"].append(turn)
            cur["pause_ms"] = s["pause_ms"]
        else:
            takes.append({"turns": [turn], "pause_ms": s["pause_ms"]})
    return takes


def trim(pcm, floor=90, keep=0.05):
    """Cut silence at both ends so that written pauses last as long as written."""
    a = array.array("h", pcm)
    loud = [i for i in range(0, len(a), 120) if max(map(abs, a[i:i + 120])) > floor]
    if not loud:
        return pcm
    pad = int(RATE * keep)
    return a[max(0, loud[0] - pad):loud[-1] + 120 + pad].tobytes()


spent = set()  # speech models whose daily quota ran out


def split_turns(pcm, turns, misfit=None, shortest=20):
    """Find each turn in a take, as (start, end) samples, or None. The boundaries are the
    silences that best fit the length of every line (dynamic programming). misfit(turn, start, end)
    can add a cost, e.g. when the pitch belongs to another speaker."""
    a, step = array.array("h", pcm), RATE // 100  # 10 ms frames
    quiet = [max(map(abs, a[i:i + step])) < 180 for i in range(0, len(a), step)]
    runs, i = [], 0  # silences of `shortest` frames or more, as (start, end)
    while i < len(quiet):
        j = i
        while j < len(quiet) and quiet[j]:
            j += 1
        if j - i >= shortest and i and j < len(quiet):
            runs.append((i, j))
        i = max(j, i + 1)
    n, m = len(turns), len(runs)
    if m < 1.3 * (n - 1) and shortest > 5:  # a fast exchange: look for shorter gaps
        return split_turns(pcm, turns, misfit, shortest - 5)
    if m < n - 1:
        return None
    marks, prev = [0], 0  # frames of sound before each silence
    for start, end in [*runs, (len(quiet), 0)]:
        marks.append(marks[-1] + start - prev)
        prev = end
    size = [len("".join(words(t["text"]))) + 5 + 7 * len(re.findall(r"<(?!\w+ pause>)", t["text"])) for t in turns]
    rate = marks[-1] / sum(size)
    heads, tails = [0] + [e for _, e in runs], [b for b, _ in runs] + [len(quiet)]
    best = [[math.inf] * (m + 2) for _ in range(n + 1)]
    back = [[0] * (m + 2) for _ in range(n + 1)]
    best[0][0] = 0
    for t in range(1, n + 1):
        for k in range(t, m + 1) if t < n else [m + 1]:
            bonus = 0.8 * min((runs[k - 1][1] - runs[k - 1][0]) / 100, 1.5) if t < n else 0
            for p in range(t - 1, k):
                cost = best[t - 1][p] - bonus + math.log(
                    (marks[k] - marks[p] + 5) / (size[t - 1] * rate + 5)) ** 2
                if misfit and cost < best[t][k]:
                    cost += misfit(turns[t - 1], heads[p] * step, tails[k - 1] * step)
                if cost < best[t][k]:
                    best[t][k], back[t][k] = cost, p
    cuts, k = [], m + 1
    for t in range(n, 1, -1):
        k = back[t][k]
        cuts.insert(0, k)
    edges = [0] + [x * step for c in cuts for x in runs[c - 1]] + [len(a)]
    return list(zip(edges[::2], edges[1::2]))


def retime(pcm, turns):
    """Set the silence before each turn to its gap_ms."""
    spans = split_turns(pcm, turns) if len(turns) > 1 else None
    if not spans:
        return pcm
    a, out, edge = array.array("h", pcm), array.array("h"), RATE // 25  # keep 40 ms of room tone
    for i, (start, end) in enumerate(spans):
        if i:
            out += array.array("h", bytes(2 * max(0, RATE * turns[i].get("gap_ms", TURN_GAP) // 1000 - 2 * edge)))
        out += a[max(0, start - edge):end + edge]
    return out.tobytes()


def speak(turns, fresh=False):
    """Perform one take. Returns 24 kHz mono 16-bit PCM."""
    return retime(record(turns, fresh), turns)


def legacy_body(turns, voices):
    """Request for the 3.1 model, which takes its directions inside the prompt."""
    lines = "\n".join(f"{t['speaker']}: " + (f"[{t['style']}] " if t.get("style") else "")
                      + re.sub(r"<([^<>]+)>", r"[\1]", t["text"]) for t in turns)
    voice = lambda v: {"voiceConfig": {"prebuiltVoiceConfig": {"voiceName": v}}}
    speech = voice(next(iter(voices.values()))) if len(voices) == 1 else {"multiSpeakerVoiceConfig": {
        "speakerVoiceConfigs": [{"speaker": s, **voice(v)} for s, v in voices.items()]}}
    return {"contents": [{"parts": [{"text":
        "Perform this story in natural Manila Tagalog. Full, clear voices at normal speaking volume, engaging and "
        "emotionally alive. NEVER whisper: gentle and sad lines stay voiced and easy to hear. Text in [brackets] is direction and is never spoken. Everyone talks "
        "casually, like real people in daily life: never flirty, seductive, breathy or like an announcer. Each "
        "character keeps exactly the same voice, pitch range and accent in every line; only the emotion changes. "
        "Leave one full second of silence between lines.\n\n" + lines}]}],
        "generationConfig": {"responseModalities": ["AUDIO"], "speechConfig": speech}}


def record(turns, fresh=False):
    voices = {}
    for t in turns:
        if t["voice"] not in VOICES:
            raise AgentError(f"Unknown voice: {t['voice']}")
        voices[t["speaker"]] = t["voice"]
    duo = len(voices) > 1
    content = []
    for t in turns:
        meta = {"type": "speech_metadata"}
        if duo:
            meta["speaker"] = t["speaker"]
        if t.get("style"):
            meta["style"] = t["style"]
        content.append({"type": "text", "text": t["text"], **({"annotations": [meta]} if len(meta) > 1 else {})})
    body = {
        "store": False,
        "input": [{"type": "user_input", "content": content}],
        "response_format": {"type": "audio", "mime_type": "audio/l16", "sample_rate": RATE},
        "generation_config": {"speech_config":
            {"speakers": [{"speaker": s, "voice": v} for s, v in voices.items()]} if duo
            else [{"voice": next(iter(voices.values()))}]},
    }
    bodies = {m: {**body, "model": m} for m in TTS}
    for m in TTS:
        if "3.8" not in m:
            if any("-" in v for v in voices.values()):  # library voices need a 3.8 model
                del bodies[m]
            else:
                bodies[m] = {"model": m, **legacy_body(turns, voices)}
    files = {m: CACHE / (hashlib.sha256(json.dumps(b, sort_keys=True).encode()).hexdigest()[:24]
                         + ".pcm") for m, b in bodies.items()}
    if not fresh:
        for file in files.values():
            if file.exists():
                return file.read_bytes()
    for model, file in files.items():
        if model in spent:
            continue
        for _ in range(2):  # the model occasionally returns no audio
            try:
                if "contents" in bodies[model]:
                    res = call(f"models/{model}:generateContent",
                               {k: v for k, v in bodies[model].items() if k != "model"}, timeout=300)
                else:
                    res = call("interactions", bodies[model], timeout=300)
            except AgentError as e:
                if e.code == 429 and "per day" in str(e):
                    spent.add(model)
                    print(f"warning: today's free quota for {model} is used up", file=sys.stderr)
                    break
                raise
            pcm = b"".join(base64.b64decode(c["data"]) for s in res.get("steps", [])
                           for c in s.get("content", []) if c.get("type") == "audio")
            pcm = pcm or b"".join(base64.b64decode(p["inlineData"]["data"]) for c in res.get("candidates", [])
                                  for p in c.get("content", {}).get("parts", []) if "inlineData" in p)
            if pcm[:4] == b"RIFF":
                pcm = pcm[44:]
            if pcm:
                pcm = trim(pcm[:len(pcm) // 2 * 2])
                CACHE.mkdir(parents=True, exist_ok=True)
                tmp = file.with_suffix(f".{os.getpid()}-{time.monotonic_ns()}")
                tmp.write_bytes(pcm)
                tmp.replace(file)
                return pcm
    if spent.issuperset(bodies):
        spent.clear()  # look again next time: the quota resets daily
        raise AgentError("Today's Gemini speech quota is used up. It resets at midnight Pacific time, or turn on "
                         "billing in AI Studio. Finished takes are saved, so running this again continues from here.", 429)
    raise AgentError(f"No audio came back for: {turns[0]['text'][:60]}")


def wav(pcm):
    buf = io.BytesIO()
    with wave.open(buf, "wb") as w:
        w.setnchannels(1), w.setsampwidth(2), w.setframerate(RATE)
        w.writeframes(pcm)
    return buf.getvalue()


def transcribe(pcm):
    file = CACHE / (hashlib.sha256(pcm).hexdigest()[:24] + ".txt")
    if file.exists():
        return file.read_text(encoding="utf-8")
    body = {"contents": [{"parts": [
        {"inlineData": {"mimeType": "audio/wav", "data": base64.b64encode(wav(pcm)).decode()}}]}]}
    for model in TRANSCRIBERS:
        if model in spent and model != TRANSCRIBERS[-1]:
            continue
        try:
            res = call(f"models/{model}:generateContent", body)
            break
        except AgentError as e:
            if e.code != 429 or model == TRANSCRIBERS[-1]:
                raise
            spent.add(model)
    text = " ".join(p.get("text", "") for p in res["candidates"][0].get("content", {}).get("parts", []))
    CACHE.mkdir(parents=True, exist_ok=True)
    file.write_text(text, encoding="utf-8")
    return text


def transcribe_many(clips, batch=14):
    """Transcribe short clips, many per request, with the director models."""
    files = [CACHE / (hashlib.sha256(c).hexdigest()[:24] + ".txt") for c in clips]
    todo = [i for i, f in enumerate(files) if not f.exists()]

    def run(ids):
        parts = []
        for n, i in enumerate(ids):
            parts += [{"text": f"CLIP {n}"}, {"inlineData": {
                "mimeType": "audio/wav", "data": base64.b64encode(wav(clips[i])).decode()}}]
        parts.append({"text": f"These are {len(ids)} separate short Tagalog/Taglish clips. Transcribe each one verbatim, "
                              "only the words in that clip. Use an empty string for a clip with no words."})
        got = ask_director({"contents": [{"parts": parts}], "generationConfig": {
            "responseMimeType": "application/json", "responseSchema": {"type": "ARRAY", "items": {
                "type": "OBJECT", "required": ["clip", "text"],
                "properties": {"clip": {"type": "INTEGER"}, "text": {"type": "STRING"}}}}}})
        said = {g["clip"]: g["text"] for g in got}
        if set(said) != set(range(len(ids))):
            if len(ids) == 1:
                said = {0: " ".join(said.values())}
            else:  # it lost count: try smaller batches
                run(ids[:len(ids) // 2])
                return run(ids[len(ids) // 2:])
        for n, i in enumerate(ids):
            files[i].write_text(said[n], encoding="utf-8")

    with ThreadPoolExecutor(3) as pool:
        list(pool.map(run, [todo[i:i + batch] for i in range(0, len(todo), batch)]))
    return [f.read_text(encoding="utf-8") for f in files]


def perform(plan, check=False, saver=False):
    takes = group_takes(plan, saver)

    def one(numbered):
        n, take = numbered
        pcm = speak(take["turns"])
        if check:
            want = "".join(words(" ".join(t["text"] for t in take["turns"])))
            score = lambda audio: difflib.SequenceMatcher(None, want, "".join(words(transcribe(audio))), False).ratio()
            best = score(pcm) if want else 1
            for _ in range(0 if saver else 2):
                if best >= 0.8:
                    break
                again = speak(take["turns"], fresh=True)
                if (new := score(again)) > best:
                    best, pcm = new, again
            print(f"take {n}/{len(takes)}: {len(pcm) / 2 / RATE:.1f}s, words heard {best:.0%}", flush=True)
        else:
            print(f"take {n}/{len(takes)}: {len(pcm) / 2 / RATE:.1f}s", flush=True)
        return pcm

    with ThreadPoolExecutor(3) as pool:
        audio = list(pool.map(one, enumerate(takes, 1)))
    return b"".join(a + bytes(2 * (RATE * max(t["pause_ms"], 250) // 1000)) for a, t in zip(audio, takes))


class Handler(BaseHTTPRequestHandler):
    def reply(self, code, body, ctype="application/json"):
        if not isinstance(body, bytes):
            body = json.dumps(body, ensure_ascii=False).encode()
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def local(self):
        # Refuse other sites' pages (and DNS rebinding) so they cannot spend the key.
        host = self.headers.get("Host", "")
        origin = self.headers.get("Origin")
        return host.rsplit(":", 1)[0] in ("127.0.0.1", "localhost") and origin in (None, f"http://{host}")

    def do_GET(self):
        if not self.local():
            return self.reply(403, {"error": "Local use only"})
        if self.path == "/":
            return self.reply(200, (HERE / "index.html").read_bytes(), "text/html; charset=utf-8")
        if self.path == "/api/voices":
            return self.reply(200, [{"id": i, "label": l, "about": d} for i, (l, d) in VOICES.items()])
        self.reply(404, {"error": "Not found"})

    def do_POST(self):
        if not self.local():
            return self.reply(403, {"error": "Local use only"})
        try:
            q = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
            if self.path == "/api/speak":
                return self.reply(200, speak(q["turns"], q.get("fresh", False)), "application/octet-stream")
            if self.path == "/api/direct":
                if q["mode"] == "read":
                    plan = direct_script(q["text"], q["voice"], q["intensity"])
                    return self.reply(200, {**plan, "takes": group_takes(plan, q.get("saver", False))})
                parts = [{"text": q["text"]}] if q.get("text") else []
                if q.get("audio"):
                    parts += [{"text": "(The user spoke this request.)"},
                              {"inlineData": {"mimeType": "audio/wav", "data": q["audio"]}}]
                plan = direct(parts, q.get("history", []), "tell", q["voice"], q["intensity"])
                return self.reply(200, {**plan, "takes": group_takes(plan, q.get("saver", False))})
            self.reply(404, {"error": "Not found"})
        except AgentError as e:
            self.reply(502, {"error": str(e)})
        except (ValueError, KeyError, TypeError) as e:
            self.reply(400, {"error": f"Bad request: {e!r}"})
        except (BrokenPipeError, ConnectionResetError):
            pass  # the page was closed or the story stopped

    def log_message(self, *a):
        pass


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    what = ap.add_mutually_exclusive_group()
    what.add_argument("--tell", metavar="REQUEST", help="write and perform a story")
    what.add_argument("--read", metavar="FILE", help="perform a text file word for word (- for stdin)")
    ap.add_argument("-o", "--out", default="kwento.wav", help=".wav, or .mp3 (needs ffmpeg)")
    ap.add_argument("--voice", default=DEFAULT_VOICE, choices=VOICES, metavar="ID", help="narrator: " + ", ".join(VOICES))
    ap.add_argument("--intensity", default="madamdamin", choices=INTENSITY)
    ap.add_argument("--cast", action="append", default=[], metavar="NAME=ID", help="voice for a script character")
    ap.add_argument("--check", action="store_true", help="transcribe each take and redo the ones that lost words")
    ap.add_argument("--saver", action="store_true", help="free tier: pack whole scenes into few requests")
    ap.add_argument("--port", type=int, default=8420)
    a = ap.parse_args()
    if not (a.tell or a.read):
        print(f"Kwentista: http://127.0.0.1:{a.port}  (Ctrl+C to stop)", flush=True)
        try:
            ThreadingHTTPServer(("127.0.0.1", a.port), Handler).serve_forever()
        except KeyboardInterrupt:
            return
    try:
        if a.tell:
            plan = direct([{"text": a.tell}], narrator=a.voice, intensity=a.intensity)
        else:
            text = sys.stdin.read() if a.read == "-" else Path(a.read).read_text(encoding="utf-8")
            cast = dict(c.split("=", 1) for c in a.cast if "=" in c)
            if bad := [c for c in a.cast if c.split("=", 1)[-1] not in VOICES]:
                ap.error(f"unknown voice in --cast {bad[0]}")
            plan = screenplay(text, a.voice, cast) if is_screenplay(text) else direct_script(text, a.voice, a.intensity)
        print(f"# {plan['title']}\n# {plan['cast']}")
        for s in plan["segments"]:
            print(f"[{s['speaker']} | {s['emotion']} | {s['style']}] {s['text']}")
        pcm = perform(plan, a.check, a.saver)
    except AgentError as e:
        sys.exit(f"error: {e}")
    out = Path(a.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    if out.suffix.lower() == ".mp3":
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "-", "-b:a", "128k", str(out)], input=wav(pcm), check=True)
    else:
        out.write_bytes(wav(pcm))
    print(f"\n{out}  ({len(pcm) / 2 / RATE:.0f}s)")


if __name__ == "__main__":
    main()
