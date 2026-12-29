# claudeskillgraphics

Claude Code skills for 3D, animation, and visual design, vendored under `.claude/skills/`.

| Skills | Source |
| --- | --- |
| `threejs-*` (18 skills, three.js r188) | [CloudAI-X/threejs-skills](https://github.com/CloudAI-X/threejs-skills) |
| `gsap-*` (core, frameworks, performance, plugins, react, scrolltrigger, timeline, utils) | [greensock/gsap-skills](https://github.com/greensock/gsap-skills) |
| `design-dna` | [zanwei/design-dna](https://github.com/zanwei/design-dna) |
| `motion-design` | [lottiefiles/motion-design-skill](https://github.com/lottiefiles/motion-design-skill) |
| `genjutsu` | [genjutsu.athevon.dev](https://genjutsu.athevon.dev) |
| `hyperframes`, `hyperframes-cli`, `hyperframes-registry`, `media-use`, `reverse-any-video`, `style-sampling` | [heygen-com/hyperframes](https://github.com/heygen-com/hyperframes) core set, v0.10.81 (Apache-2.0). HTML → video |
| `ghost-editor` | [kurbaitaev/ghost-editor](https://github.com/kurbaitaev/ghost-editor) v0.5.0 (MIT), without its demo media. Talking-head recordings → vertical reels |
| `animated-infographic`, `animation-principles`, `chart-animation`, `explainer-video`, `javascript-animation`, `lower-thirds`, `motion-art-direction`, `remotion-video`, `repo-launch-video`, `talking-head-b-roll` | [iart-ai/motion-skills](https://github.com/iart-ai/motion-skills) |
| `earshot`, `real-sound` | [Leonxlnx/earshot](https://github.com/Leonxlnx/earshot) v1.0.0 (MIT). Makes sound effects from words, checks audio, and builds soundtracks |
| `real-sfx`, `hyperframes-to-after-effects` | [Clipwing/skills](https://github.com/Clipwing/skills) at `edbefcb` (no licence file in the source repo). Sound design for motion videos; HyperFrames → editable After Effects project |
| `ui-promo-motion` | Original. Learned from nine reference promo videos: style guide, GSAP motion kit, a CSS 3D camera rig, an HTML → MP4 frame-by-frame renderer, and voice-over / music / SFX tools |

## Using them

- **In this repo:** open it with Claude Code and the skills load automatically.
- **In another project:** copy the folders you want into that project's `.claude/skills/`.
- **Everywhere on your machine:** copy them into `~/.claude/skills/`.

## Projects

- [`projects/lsync-glow`](projects/lsync-glow): a 40 s brand-glow 3D reel for the LSC Digital Transparency Board (LSynC)
- [`projects/lsync-promo`](projects/lsync-promo): the first, bright 48 s promo for LSynC

## Rendering videos (`ui-promo-motion`)

```sh
cd .claude/skills/ui-promo-motion && npm install      # gsap + Inter, served locally while rendering
node scripts/render.cjs kit/template.html demo.mp4 --fps 30 --mb 4
```

Requires Node 18+, `ffmpeg`, and Playwright with Chromium (`npm i -g playwright && npx playwright install chromium`).

## Video tools

`ffmpeg`, [yt-dlp](https://github.com/yt-dlp/yt-dlp) and [Whisper](https://github.com/openai/whisper) are programs, not skills. Install them with:

```sh
bash scripts/setup-video-tools.sh
```

`ghost-editor` also needs its sound library (`python3 .claude/skills/ghost-editor/scripts/library_restore.py`) and, for its B-roll checks, a `GEMINI_API_KEY`.

`earshot` is installed by the same script. Its listening checks download about 1.1 GB of models on first use.

### Voice-over

```sh
bash scripts/setup-voiceover.sh       # about 5 GB: VoxCPM2, one of the engines VoiceStudio uses
~/.local/share/voxcpm/bin/python scripts/voiceover.py out.wav "So we showed up." --voice "A friendly young Filipino man, warm and energetic"
```

[VoiceStudio](https://github.com/debpalash/VoiceStudio) itself is a desktop app (AGPL-3.0) and is not vendored. Its default voice model, OmniVoice, is licensed for non-commercial use only; VoxCPM2 is Apache-2.0. Label AI voices as AI-generated.

Not vendored: [MotionClone](https://github.com/blixvip/MotionClone) (a Windows desktop app) and [awesome-claude-video-skills](https://github.com/zhuyansen/awesome-claude-video-skills) (a directory of links).

## HyperFrames

Ask for a video with `/hyperframes`. The skills run the `hyperframes` CLI from npm (downloaded on first use); rendering needs `ffmpeg` and Chrome.
The CLI and `media-use` send usage telemetry by default. Set `HYPERFRAMES_NO_TELEMETRY=1` to turn it off.

## Updating

For the third-party skills, re-run the installer from the repo root without `-g` and commit the result:

```sh
npx skills add cloudai-x/threejs-skills -a claude-code -y
npx skills add iart-ai/motion-skills -a claude-code -y
npx skills add greensock/gsap-skills -a claude-code -y
npx skills add zanwei/design-dna -a claude-code -y
npx skills add lottiefiles/motion-design-skill -a claude-code -y
npx skills add https://genjutsu.athevon.dev -a claude-code -y
npx skills add heygen-com/hyperframes -a claude-code -y --skill hyperframes hyperframes-cli hyperframes-registry media-use reverse-any-video style-sampling
```

Skills run with full agent permissions — review changes before committing.
