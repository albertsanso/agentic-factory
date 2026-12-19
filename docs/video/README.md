# Video podcast pipeline

Turns the code, the `.md` docs and the archived OpenSpec changes into two-host video episodes. Plan: [../plans/sample-video-1.plan.md](../plans/sample-video-1.plan.md).

Needs Python 3 with PyYAML, Node 22 and `git`. No ffmpeg: Remotion renders the MP4 and MP3 itself. Everything generated goes to `build/` (git-ignored).

```bash
make -C docs/video collect EP=ep01        # 1. source bundle for Claude: build/ep01/bundle.md
#                                           2. Claude writes episodes/ep01/script.yaml and diagrams/*.mmd (a person reviews)
make -C docs/video check EP=ep01          # 3. every citation, line range and diagram node must exist
make -C docs/video ep01                   # 4-6. voices, timeline, ep01.mp4 + ep01.mp3 + ep01.srt
make -C docs/video ep01 TTS=gemini        #      real voices (GEMINI_API_KEY); TTS=elevenlabs also works
make -C docs/video still EP=ep01 FRAME=900   # one frame as PNG, to check a scene
make -C docs/video studio EP=ep01         # live preview in the browser
```

`TTS=placeholder` (the default) writes silence timed to the words, so the whole video builds and can be checked without a key. Audio is cached per turn: editing one line voices one line again.

## Files

| Path | What |
| --- | --- |
| `series.yaml` | Hosts, voices, episodes and their sources |
| `episodes/<ep>/script.yaml` | Segments, one visual each; turns with `cites`, `show`, `focus`, `highlight` (format in its header) |
| `episodes/<ep>/diagrams/*.mmd` | Mermaid sources; node ids letters and digits only |
| `tts/lexicon.yaml` | How the voices should say technical names; captions keep the original |
| `tools/` | `collect`, `check_citations`, `excerpt`, `tts`, `assemble` |
| `remotion/` | Renders `build/<ep>/public/timeline.json`: title, card, diagram, code and timeline scenes |

Code on screen is always cut from the committed file by `excerpt.py`, never typed into the script.
