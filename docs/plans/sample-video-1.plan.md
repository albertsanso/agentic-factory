# Plan: video podcast tutorials from the codebase (sample video 1)

Dec 19, 2026. Builds on [ai-video-podcast-tutorials-from-your-codebase.md](../ai-video-podcast-tutorials-from-your-codebase.md).

## Goal

Turn the implementation, the `.md` documents and the archived OpenSpec changes into a series of short video podcasts that explain how the agentic software factory was built:

- the basic concepts,
  - a general overview, with diagrams,
- the functional blocks and architectural components, how they were developed step by step, and where the system can be extended.

This plan picks the tools, defines a pipeline that lives in the repository, outlines the series, and scopes a first sample episode that proves the pipeline end to end.

## Which AI for which job

No single provider does all of it well. Split the work by what each is good at:

| Job | Choice | Why | Fallback |
| --- | --- | --- | --- |
| Read the code and docs, outline, write scripts, choose code excerpts | **Claude Opus 5.5** (`claude-opus-5-5`), through Claude Code in this repository | Reads a large Java codebase and the OpenSpec archive accurately and can cite the file or change behind each claim. Claude Code already has the repo, `AGENTS.md` and the skills. | Claude API with the same prompts, for a non-interactive run |
| Diagram and animation code (Mermaid or D2, Remotion components) | **Claude** | Generated as source code, rendered deterministically | — |
| Voices (two hosts) | **Gemini multi-speaker TTS** | Generates a two-speaker dialogue in one call, so turn-taking sounds natural | **ElevenLabs** (dialogue or per-line); OpenAI TTS per line, spliced |
| Visuals | **No generative video.** Diagrams rendered from source, code shown from the real files, animated with **Remotion** | Video models invent labels and code; technical visuals must be exact | Marp slides + ffmpeg for a lower-effort build |
| Quick format test | **NotebookLM** Audio/Video Overview from the `.md` docs and the archive | Minutes to a first impression of the format | — |

ChatGPT and Gemini are not needed for the content: Claude is the better reader of this codebase, and Gemini's role is limited to the voice. The TTS step sits behind a small interface so that the voice provider can be swapped without touching the rest.

Product names, features and prices change quickly. Check the current Gemini TTS and ElevenLabs documentation (voices, multi-speaker limits, terms for published audio) before step 4.

## Source material

| Source | What it gives the series | Size |
| --- | --- | --- |
| `README.md`, `AGENTS.md`, module `AGENTS.md` files | Vocabulary, processes, trust levels, module responsibilities | ~27k words, together with `docs/requirements` |
| `docs/requirements/project-structure-and-modules.md` | Target structure, dependency rules, orchestrator design, "First slice" | (included above) |
| `docs/requirements/initial/` | The original technical overview: the "why" of the project | (included above) |
| `openspec/changes/archive/` (21 changes, Dec 13–19) | The development story: each `proposal.md` has a *Why* and a *What changes*, each `design.md` the decisions and alternatives | ~75k words |
| `openspec/specs/` | Current behaviour, per capability | — |
| `git log` (initial commit `aa2d3fa`, 174 commits) | Dates, order, and the first slice that predates the archive | — |
| `config/` (agents, workflows, repositories, risk, prices, artifact types) | The extension points that need no code | — |

Everything together is about 140k tokens. It fits one Claude context, but the pipeline feeds each episode only the sources it needs: the scripts get more precise and the cost stays low.

## The series

Six episodes of 8–12 minutes. The archive groups naturally into arcs by date and theme.

| # | Episode | Content | Main sources |
| --- | --- | --- | --- |
| 1 | **What is an agentic software factory?** | Intent → work item → runs → Coder and Tester → patch or pull request. Vocabulary: intent, work item, stage, run, sandbox, gate, agent version. The five processes and why they are split by trust level. | `README.md`, `AGENTS.md`, `docs/requirements/initial/`, first slice section |
| 2 | **The first slice, inside** | Bounded contexts and roles (`-api`, `-core`, `-persistence`, `-runtime`...), DDD with command and query buses, the outbox and "one transition per event" with DBOS, a run from claim to collected diff. | `project-structure-and-modules.md`, `asf-orchestrator`, `asf-platform` |
| 3 | **Making it survive** (Dec 13) | Hardening found by real runs: `keep-attempts-when-tools-are-down` (300 intents, 238 blocked), `preserve-non-ascii-sandbox-commands`, `report-sandbox-ended-during-collection`, `validate-repository-on-intake`, `verify-on-real-environments` | 5 archived changes |
| 4 | **Control and cost** (Dec 14) | `configure-workflows`, `loop-back-failed-verification`, `resume-blocked-work-items`, `harden-event-delivery`, `meter-model-usage`, `add-run-budgets` | 6 archived changes |
| 5 | **People in the loop** (Dec 15–16) | `add-risk-gates`, `authenticate-services`, `deliver-pull-requests`, `follow-pull-requests`, `govern-tool-calls`, `add-observability` | 6 archived changes |
| 6 | **Agents as versioned configuration, and how to extend the factory** (Dec 17–19) | `add-agent-registry`, `store-artifacts`, `keep-agent-transcripts`, `redact-model-traffic`; then a tour of the extension points and the roadmap | 4 archived changes, `config/`, `openspec/ROADMAP.md` |

Each change segment in episodes 3–6 follows the same shape, taken from its OpenSpec files: **the problem** (proposal *Why*, with the evidence it cites) → **the decision** (design, including the rejected alternative) → **what changed in the code** (a diagram delta and one real excerpt) → **what it opened up** (the extension point or the next change).

### Extension points to show (episode 6, and wherever they first appear)

| Extension point | Where | No code needed? |
| --- | --- | --- |
| New agent role or version: model, effort, tools, limits, prompt | `config/agents/<role>/<version>/` | Yes |
| New workflow version: stages, rework rounds, gates | `config/workflows/` | Yes |
| Repositories an intent may name, GitHub delivery | `config/repositories.yaml` | Yes |
| Risk tiers and required approvals, model prices, artifact types | `config/policies/`, `config/model-prices.yaml`, `config/artifact-types/` | Yes |
| Another source host than GitHub | `SourceHost` port in `asf-change-delivery-core` | No: a new adapter |
| A new reaction to an event | `Subscription` + `WorkflowInterpreter` in the orchestrator | No |
| A new command or query | handler pair in `core.application.<use case>`, registered by hand in the runtime | No |
| A new bounded context | module roles, own schema and Flyway history, `PlatformConfiguration`, `SecurityConfiguration` rule | No |
| A new tool for agents | tool catalogue in `asf-tool-gateway` | No |

## Pipeline

Everything lives in `docs/video/`, under version control, so an episode can be rebuilt when the code changes and each new archived change can become a new segment.

```
docs/video/
  README.md                 how to run each step
  series.yaml               episode list: id, title, sources, length
  prompts/                  instructions for Claude, one per step
  episodes/ep01/
    sources.txt             files and change IDs fed to Claude
    outline.md              reviewed by a person before the script
    script.yaml             dialogue, visuals, citations (the single source of truth)
    diagrams/*.mmd|*.d2     diagram sources
  tools/
    collect.py              build the source bundle of an episode
    check_citations.py      every cited path, symbol and change ID must exist
    excerpt.py              cut code excerpts from the real files by path and line range
    tts.py                  script.yaml -> audio per turn, with durations (provider interface)
  remotion/                 React project: scenes and the composition
  build/                    generated: svg, wav, mp4, srt (git-ignored)
```

### Step 1. Collect

`collect.py ep03` reads `series.yaml` and concatenates the episode's sources into one bundle with file headers: the relevant `AGENTS.md` files, the archived changes' `proposal.md`, `design.md`, `tasks.md` and spec deltas, and the `git log` lines for those dates. Deterministic, no AI.

### Step 2. Outline and script (Claude)

Run in Claude Code (a slash command such as `/video-script ep03`), or with the Claude API for batch runs. Two passes:

1. **Outline**: segments, the point of each, its diagram, its code excerpt, its length. A person reviews `outline.md`; this is the cheapest place to fix the story.
2. **Script**: `script.yaml`, a dialogue between two hosts — *Host A* built the system, *Host B* is a developer meeting it for the first time and asks the newcomer's questions.

```yaml
episode: ep03
title: Making it survive
segments:
  - id: keep-attempts
    visual: { type: diagram, src: diagrams/claim-before-tools.mmd, reveal: [worker, toolgw, runs] }
    turns:
      - speaker: B
        text: So a tool gateway was down for a few seconds. Why did that sink 238 work items?
      - speaker: A
        text: Because a worker claimed a run before it knew it could reach its tools...
        cites: [openspec/changes/archive/2026-12-13-keep-attempts-when-tools-are-down/proposal.md]
  - id: keep-attempts-code
    visual: { type: code, file: <path>, lines: "40-62", highlight: [48, 55] }
```

Rules in the prompt: every factual turn cites a file or change ID; code is referenced by path and line range, never typed into the script; diagrams name only types and modules that exist; plain spoken English, short sentences; no marketing tone.

### Step 3. Check (deterministic, then a person)

- `check_citations.py` fails if a cited path, change ID or class name does not exist, or if a code reference points past the end of a file.
- A second Claude pass reads the script against its sources and lists claims that the sources do not support.
- A person reads the script once. Nothing is voiced before this gate.

### Step 4. Visuals

- Diagrams: Mermaid (`@mermaid-js/mermaid-cli`) or D2 to SVG. Use the same names as the code; one base diagram of the five processes is reused and annotated in each episode.
- Code: `excerpt.py` cuts the lines from the real file at the commit the episode is built from and records the commit hash. Remotion shows them with highlighted lines.
- Scene types in Remotion: title card, diagram with step-by-step reveal, call path that lights up (for example intent → outbox → workflow → run → sandbox → diff), code with highlights, diff, timeline of archived changes, "extension point" card that shows a config file.

### Step 5. Voices

`tts.py` sends the turns to the TTS provider in chunks of a few turns (Gemini multi-speaker), one voice per host, and writes one audio file per turn plus its duration to `build/ep03/audio.json`. Pronunciation hints for names like DBOS, MCP, OpenSpec and `asf-` modules go in a small lexicon file. Audio is cached by a hash of the text and voice, so editing one turn regenerates only that turn.

### Step 6. Assemble

Remotion reads `script.yaml` and `audio.json`, so each scene lasts as long as its speech and reveals are timed to turns. Captions come from the script text, not from speech recognition, so they are exact; export them as `.srt` too. Outputs: `ep03.mp4` (1080p), `ep03.mp3` (audio-only podcast), `ep03.srt`.

One command builds an episode: `make -C docs/video ep03` (collect is manual-free; outline and script need the person's review between them).

### Keeping it current

When a change is archived, a step in the archive routine (or a separate slash command) adds a segment stub for it to the next open episode's `series.yaml` entry. Rebuilding an episode at a newer commit re-cuts the code excerpts; `check_citations.py` flags any that no longer match.

## Sample video 1

Prove the whole pipeline on a short piece before writing the series.

- **Scope**: a 5–7 minute cut of episode 1, *What is an agentic software factory?*, plus one change segment, `keep-attempts-when-tools-are-down`, to test the change-segment shape with real evidence (300 intents, 238 blocked) and a code excerpt.
- **Visuals**: the five-process diagram, one animated call path (intent to pull request), one code excerpt, one timeline card.
- **Done when**: the mp4, mp3 and srt render from one command; every citation passes the check; a person who does not know the project can explain afterwards what an intent, a run and a sandbox are, and why the processes are split.
- **Decide after it**: voices (Gemini vs ElevenLabs), visual style, episode length, whether talking avatars add anything (expected: no).

### Tasks

1. [ ] Optional, half an hour: feed the `.md` docs and the archive to NotebookLM and listen to its overview, to calibrate tone and length.
2. [ ] Install the tools that are missing on this machine: `ffmpeg`, `@mermaid-js/mermaid-cli` (or `d2`); create the Remotion project in `docs/video/remotion` (Node is installed).
3. [ ] Get a Gemini API key with TTS access (and an ElevenLabs trial for comparison); keep keys out of the repository. **(owner)**
4. [ ] Write `series.yaml`, `collect.py` and the outline and script prompts.
5. [ ] Generate and review the outline for the sample. **(owner)**
6. [ ] Generate `script.yaml` and diagrams; run `check_citations.py`; review the script. **(owner)**
7. [ ] Write `excerpt.py` and `tts.py`; voice the sample with both providers.
8. [ ] Build the Remotion scenes and the composition; render mp4, mp3 and srt.
9. [ ] Watch, note what to change, and update this plan and the prompts before episode 1 in full.

### Cost and effort (rough)

- Claude: a few hundred thousand tokens per episode across outline, script and check passes — small, especially through Claude Code.
- TTS: priced per character; a 10-minute script is about 9,000–10,000 characters. Check current prices before choosing.
- Effort: the sample is mostly pipeline work, about 2–3 days. Later episodes should take a few hours each, most of it review.

## Risks

| Risk | Mitigation |
| --- | --- |
| The script states something the code does not do | Citations on every claim, deterministic check, second-pass review, human gate before voicing |
| Code on screen drifts from the repository | Excerpts are cut from files at a recorded commit, never written by the model |
| Synthetic voices mispronounce technical names | Lexicon file; listen to the sample with both providers |
| Too much detail for a podcast | Outline review; one idea per segment; details go to links in the episode notes |
| Publishing voices or content under terms that do not allow it | Check the TTS provider's terms for published audio before release **(owner)** |
| Secrets or internal data in the material | Sources are the repository's docs and code only; no logs, keys or `.env` files in the bundle |
