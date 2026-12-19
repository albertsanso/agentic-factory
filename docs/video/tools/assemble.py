#!/usr/bin/env python3
"""Step 6a: merge the script, its audio, code excerpts and diagrams into one timeline for Remotion.

    python3 docs/video/tools/assemble.py ep01 [--commit HEAD]

Reads episodes/<episode>/script.yaml and build/<episode>/audio.json (from tts.py).
Writes build/<episode>/public/timeline.json, which the Remotion project renders, and
build/<episode>/<episode>.srt. Captions are cut from the script text, so they are exact.
"""

from __future__ import annotations

import argparse
import json
import re

from common import ARCHIVE, FPS, REPO, build_dir, commit_of, episode_dir, fail, git, script, series
from excerpt import excerpt

LEAD_IN = 0.4        # seconds before the first turn of a segment
GAP = 0.35           # between turns
TAIL = 0.7           # after the last turn
TITLE_SECONDS = 4.0  # a segment without turns
CAPTION_WORDS = 14


def frames(seconds: float) -> int:
    return max(1, round(seconds * FPS))


def captions(text: str, length: int) -> list[dict]:
    """Splits a turn into caption lines at sentence or clause ends, timed by their share of words."""
    pieces, current = [], []
    for word in text.replace("`", "").split():
        current.append(word)
        ends_clause = word[-1] in ".?!:;" or (word[-1] == "," and len(current) >= CAPTION_WORDS * 0.6)
        if ends_clause or len(current) >= CAPTION_WORDS:
            pieces.append(current)
            current = []
    if current:
        pieces.append(current)
    total = sum(len(piece) for piece in pieces)
    result, start = [], 0
    for i, piece in enumerate(pieces):
        duration = length - start if i == len(pieces) - 1 else round(length * len(piece) / total)
        result.append({"from": start, "duration": max(1, duration), "text": " ".join(piece)})
        start += duration
    return result


def timeline_items(visual: dict) -> list[dict]:
    initial = git("log", "--reverse", "--date=short", "--format=%ad|%s").splitlines()[0].split("|")
    items = [{"id": "first-slice", "date": initial[0], "label": "First slice (initial commit)"}]
    for directory in sorted(ARCHIVE.iterdir()):
        match = re.match(r"(\d{4}-\d{2}-\d{2})-(.+)", directory.name)
        if directory.is_dir() and match:
            items.append({"id": match.group(2), "date": match.group(1),
                          "label": match.group(2).replace("-", " ").capitalize()})
    return items


def resolve_visual(episode_id: str, visual: dict, commit: str) -> dict:
    kind = visual.get("type")
    resolved = dict(visual)
    if kind == "diagram":
        path = episode_dir(episode_id) / visual["src"]
        if not path.is_file():
            fail(f"diagram {visual['src']} does not exist")
        resolved["mermaid"] = path.read_text(encoding="utf-8")
    elif kind == "code":
        resolved["excerpt"] = excerpt(visual["file"], visual["lines"], commit)
    elif kind == "timeline":
        resolved["items"] = timeline_items(visual)
    elif kind == "card":
        resolved["bullets"] = [b if isinstance(b, dict) else {"id": str(i), "text": b}
                               for i, b in enumerate(visual.get("bullets", []))]
    elif kind != "title":
        fail(f"unknown visual type '{kind}'")
    return resolved


def srt_time(frame: int) -> str:
    millis = round(frame * 1000 / FPS)
    hours, millis = divmod(millis, 3_600_000)
    minutes, millis = divmod(millis, 60_000)
    seconds, millis = divmod(millis, 1000)
    return f"{hours:02}:{minutes:02}:{seconds:02},{millis:03}"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("episode")
    parser.add_argument("--commit", default="HEAD")
    args = parser.parse_args()

    data = script(args.episode)
    build = build_dir(args.episode)
    audio_path = build / "audio.json"
    if not audio_path.exists():
        fail(f"{audio_path.relative_to(REPO)} is missing; run tts.py first")
    audio = {(t["segment"], t["index"]): t for t in json.loads(audio_path.read_text())["turns"]}
    commit = commit_of(args.commit)
    hosts = series()["hosts"]

    segments, cursor, srt = [], 0, []
    for segment in data["segments"]:
        visual = resolve_visual(args.episode, segment.get("visual", {"type": "title"}), commit)
        turns, at = [], frames(LEAD_IN) if segment.get("turns") else 0
        for index, turn in enumerate(segment.get("turns", [])):
            voiced = audio.get((segment["id"], index)) or fail(
                f"no audio for {segment['id']}[{index}]; run tts.py again after editing the script")
            length = frames(voiced["seconds"])
            lines = captions(turn["text"], length)
            turns.append({
                "from": at, "duration": length, "speaker": turn["speaker"],
                "name": hosts[turn["speaker"]]["name"], "audio": voiced["file"],
                "show": turn.get("show", []), "focus": turn.get("focus", []),
                "highlight": turn.get("highlight", []), "captions": lines,
            })
            for line in lines:
                srt.append((cursor + at + line["from"], cursor + at + line["from"] + line["duration"],
                            f"{hosts[turn['speaker']]['name']}: {line['text']}"))
            at += length + frames(GAP)
        duration = at - frames(GAP) + frames(TAIL) if turns else frames(visual.get("seconds", TITLE_SECONDS))
        segments.append({"id": segment["id"], "title": segment.get("title"), "from": cursor,
                         "duration": duration, "visual": visual, "turns": turns})
        cursor += duration

    timeline = {
        "episode": data["episode"], "title": data["title"], "subtitle": data.get("subtitle", ""),
        "commit": commit, "fps": FPS, "width": 1920, "height": 1080, "totalFrames": cursor,
        "hosts": {key: {"name": value["name"]} for key, value in hosts.items()}, "segments": segments,
    }
    public = build / "public"
    public.mkdir(exist_ok=True)
    (public / "timeline.json").write_text(json.dumps(timeline, indent=1), encoding="utf-8")
    (build / f"{args.episode}.srt").write_text(
        "".join(f"{i}\n{srt_time(a)} --> {srt_time(b)}\n{text}\n\n" for i, (a, b, text) in enumerate(srt, 1)),
        encoding="utf-8")
    print(f"{args.episode}: {len(segments)} segments, {cursor / FPS / 60:.1f} min at {commit[:9]} "
          f"-> {(public / 'timeline.json').relative_to(REPO)}, {args.episode}.srt")


if __name__ == "__main__":
    main()
