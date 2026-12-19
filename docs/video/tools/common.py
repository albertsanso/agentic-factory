"""Paths and loaders shared by the pipeline tools. Standard library plus PyYAML."""

from __future__ import annotations

import subprocess
import sys
from pathlib import Path

import yaml

VIDEO = Path(__file__).resolve().parent.parent
REPO = VIDEO.parent.parent
ARCHIVE = REPO / "openspec" / "changes" / "archive"
CHANGES = REPO / "openspec" / "changes"

FPS = 30


def fail(message: str) -> None:
    print(f"error: {message}", file=sys.stderr)
    sys.exit(1)


def series() -> dict:
    return yaml.safe_load((VIDEO / "series.yaml").read_text(encoding="utf-8"))


def episode(episode_id: str) -> dict:
    for entry in series()["episodes"]:
        if entry["id"] == episode_id:
            return entry
    fail(f"no episode '{episode_id}' in series.yaml")


def episode_dir(episode_id: str) -> Path:
    return VIDEO / "episodes" / episode_id


def build_dir(episode_id: str) -> Path:
    path = VIDEO / "build" / episode_id
    path.mkdir(parents=True, exist_ok=True)
    return path


def script(episode_id: str) -> dict:
    path = episode_dir(episode_id) / "script.yaml"
    if not path.exists():
        fail(f"{path.relative_to(REPO)} does not exist yet; write it first (prompts/script.md)")
    return yaml.safe_load(path.read_text(encoding="utf-8"))


def turns(data: dict):
    """Yields (segment, turn) for every turn of a script, in order."""
    for segment in data["segments"]:
        for turn in segment.get("turns", []):
            yield segment, turn


def git(*args: str) -> str:
    return subprocess.run(
        ["git", "-C", str(REPO), *args], check=True, capture_output=True, text=True
    ).stdout


def commit_of(ref: str = "HEAD") -> str:
    return git("rev-parse", ref).strip()


def file_at(path: str, commit: str) -> str | None:
    """The content of a repository file at a commit, or None if it does not exist there."""
    result = subprocess.run(
        ["git", "-C", str(REPO), "show", f"{commit}:{path}"], capture_output=True, text=True
    )
    return result.stdout if result.returncode == 0 else None


def change_dir(change_id: str) -> Path | None:
    """An archived change by full name (2026-12-13-x) or bare name (x), or an active change."""
    for candidate in (ARCHIVE / change_id, CHANGES / change_id):
        if candidate.is_dir():
            return candidate
    matches = sorted(ARCHIVE.glob(f"????-??-??-{change_id}"))
    return matches[0] if matches else None


def parse_lines(spec: str) -> tuple[int, int]:
    """'40-62' or '40' to a (first, last) pair, 1-based and inclusive."""
    first, _, last = str(spec).partition("-")
    return int(first), int(last or first)
