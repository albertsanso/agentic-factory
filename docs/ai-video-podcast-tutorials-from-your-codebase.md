# AI video podcast tutorials from your codebase

Dec 19, 2026 · @Albert

## Short answer

Use **Claude to understand the code and write the material**, a **multi-speaker text-to-speech (TTS) engine for the voices**, and **diagrams rendered from code for the visuals**.

Don’t use generative video models such as Sora or Veo for the visuals. They suit cinematic footage, but they make up diagram labels and code, so they don’t work for technical content.

## Recommended pipeline

The pipeline has four stages. The first one decides the quality of the result.

### 1. Extract and plan with Claude (Claude Code or Opus)

Reading a real codebase is where Claude is strongest. Point it at the repo, the `.md` docs and `openspec/changes/archive/`. Each archived change holds a proposal, design, tasks and spec deltas, so the archive is already a timeline of how the project evolved.

Ask it for a series outline, for example:

1. **Basic concepts:** the problem domain and core vocabulary
2. **System overview:** context and container diagrams
3. **Functional blocks:** the architectural components and what each owns
4. **How it was built:** one segment per archived OpenSpec change, in date order
5. **Extension points:** interfaces, plugin hooks, config, and how to add a new capability

For each episode, have it produce:

- A two-host dialogue script, with one host who knows the system and one who asks a newcomer’s questions
- Diagram source in Mermaid, D2 or PlantUML
- The code snippets or diffs to show on screen

Ask it to cite the file path or change ID behind every claim, so the script is quick to verify.

### 2. Visuals, generated deterministically

- Render the diagrams from their source to SVG. They stay accurate and can be regenerated when the code changes.
- For animation, use **Remotion** (React) or **Motion Canvas**: boxes that appear one by one, a call path that lights up, code with highlighted lines. Claude writes this code well.
- For a simpler build, use Marp or reveal.js slides plus ffmpeg.

### 3. Voices

- **Gemini multi-speaker TTS** or **ElevenLabs** give the most natural two-host podcast sound.
- **OpenAI TTS** also works, but each speaker is generated separately and the clips are spliced together.
- Talking avatars (HeyGen, Synthesia) are optional. Developers usually prefer diagrams and code on screen to a talking head.

### 4. Assembly

Combine the audio, the visuals synced to script timestamps, and captions in Remotion or ffmpeg. Keep the whole pipeline in the repo (for example `docs/video/`), so each new archived OpenSpec change can become a new episode segment.

## The quick option: NotebookLM

**NotebookLM** (Google) can turn the `.md` docs and OpenSpec files into a podcast-style Audio or Video Overview in minutes, which makes it a good first draft.

The limits are real, though. It gives little control over structure and visuals, it doesn’t read a code repo well, and it can blur details. Use it to test the format, not for the final series.

## How Claude, Gemini and ChatGPT compare

The best combination is Claude for content and diagrams, plus Gemini TTS or ElevenLabs for voices.

| Model family | Best at here | Weak at |
| --- | --- | --- |
| Claude | Reading the whole codebase, accurate scripts, diagram and animation code | No built-in voice or video output |
| Gemini | Very long context, multi-speaker TTS, NotebookLM | Code understanding is less dependable for deep architecture |
| ChatGPT | Solid all-rounder, good TTS voices | Sora isn’t suited to technical visuals |

## Notes and next steps

The tool details come from knowledge as of mid-2026 and weren’t checked against current product pages, so features and names may have changed.

- [ ] Share the repo, `.md` docs and OpenSpec archive with Claude, as a zip or a connected folder
- [ ] Generate the episode outline and review it
- [ ] Produce scripts and diagrams for a first sample episode
- [ ] Render the sample episode and decide on voices and visual style
