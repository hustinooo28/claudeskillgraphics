# Kwentista

A Filipino storytelling voice agent on the Gemini API. It writes a story or takes your script, directs the emotion line by line, casts the characters, and performs it. Python 3.9+, no packages to install (`ffmpeg` only for MP3).

```sh
cp .env.example .env        # put your AI Studio key in it; .env is never committed
python3 agent.py            # web app at http://127.0.0.1:8420
```

In the web app, type or say what you want ("Kwentuhan mo ako ng nakakatakot"), then follow up ("Ituloy mo", "Gawin mong mas nakakaiyak"). Or paste a script to have it performed word for word.

```sh
python3 agent.py --tell "kwentong aswang sa Capiz" --intensity teleserye --saver -o aswang.mp3
python3 agent.py --read script.txt --saver --check -o script.mp3
python3 agent.py --read script.txt --cast JUAN=fil-ph-assistant-2 --cast THEA=fil-ph-assistant-1 -o script.mp3
```

`--check` transcribes each take and reports how many of the words were heard. Without `--saver`, it also redoes weak takes.

## Audio film: `film.py`

Mixes a dialogue script into a finished audio film: voices, camera shutter, phone ringing, airport chime, ambience for each scene, and a phone effect on calls. Needs `numpy` and `ffmpeg`.

```sh
python3 film.py script.txt --cast JUAN=Algieba --cast THEA=Sulafat --cast DANIEL=Puck --cast NARRATOR=Charon -o film.mp3
```

- `[SFX: CAMERA SHUTTER]`, `[SFX: PHONE RINGING]`, `[SFX: CALL DISCONNECTED]` and `[SFX: AIRPORT ANNOUNCEMENT]` go on their own lines.
- Ambience follows the scene heading (KALYE/STREET, AIRPORT, ANG TAWAG, VENUE, SIMBAHAN/CHURCH).
- `[softly]` and `[whispers]` are played gently but voiced, and any line that still comes out whispered is reported.
- `--check` cuts and verifies every line by transcription. It uses one or two transcription requests per line; the free tier allows a few hundred a day.

## Tagged scripts

```
1. SIMBAHAN
JUAN: Hiniwalayan ko siya... sa telepono. [pause 0.8 s] [bitter] Ngayon, ako ang kukuha ng litrato.
```

- Numbered lines, `SCENE 1 - ...` and `### ...` are scene breaks. `JUAN (tired): ...` works like `JUAN: [tired] ...`, and `JUAN: ... [softly]` starts with a one-second beat.
- Text above the first scene is not read.
- `[pause 0.8 s]` is silence of that length.
- `[sighs]`, `[laughs]`, `[gasp]`, `[sniffs]` and similar become sounds.
- Any other tag (`[softly]`, `[voice breaking]`, `[pleading, almost in tears]`) is an acting direction. More specific directions give stronger performances.

## Free tier limits

A free key gets about 10 speech requests a day for each speech model. `--saver` ("Tipid sa quota" in the web app) packs whole scenes into each request, and finished takes are cached in `out/cache`, so an interrupted run continues where it stopped. With billing on, leave saver off: takes are shorter and the first one plays sooner.

Models can be changed with `KWENTISTA_DIRECTORS` and `KWENTISTA_TTS` (comma-separated, tried in order).
