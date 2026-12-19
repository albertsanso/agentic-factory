#!/usr/bin/env python3
"""Step 1: concatenate the sources of an episode into one bundle for Claude.

    python3 docs/video/tools/collect.py ep01

Writes build/<episode>/bundle.md and episodes/<episode>/sources.txt. Deterministic, no AI.
Only files listed in series.yaml are read, so no logs, keys or .env files enter the bundle.
"""

from __future__ import annotations

import argparse

from common import REPO, build_dir, change_dir, episode, episode_dir, fail, git

BLOCKED = (".env", ".asf/", "credentials", ".pem", ".key")


def section(title: str, body: str) -> str:
    return f"\n\n<<<<< {title} >>>>>\n\n{body.rstrip()}\n"


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("episode")
    args = parser.parse_args()

    entry = episode(args.episode)
    sources = entry.get("sources") or fail(f"{args.episode} has no sources in series.yaml")
    parts: list[str] = [f"# Source bundle for {entry['id']}: {entry['title']}\n"]
    listed: list[str] = []

    for relative in sources.get("files", []) + sources.get("code", []):
        if any(marker in relative for marker in BLOCKED):
            fail(f"refusing to bundle {relative}")
        path = REPO / relative
        if not path.is_file():
            fail(f"{relative} does not exist")
        parts.append(section(f"file: {relative}", path.read_text(encoding="utf-8")))
        listed.append(relative)

    for change_id in sources.get("changes", []):
        directory = change_dir(change_id) or fail(f"no OpenSpec change '{change_id}'")
        for path in sorted(directory.rglob("*.md")):
            relative = str(path.relative_to(REPO))
            parts.append(section(f"change {directory.name}: {relative}", path.read_text(encoding="utf-8")))
            listed.append(relative)

    log = sources.get("git_log")
    if log:
        lines = git("log", "--reverse", "--date=short", "--format=%h %ad %s",
                    f"--since={log['since']} 00:00", f"--until={log['until']} 23:59")
        parts.append(section(f"git log {log['since']}..{log['until']}", lines))
        listed.append(f"git log {log['since']}..{log['until']}")

    bundle = build_dir(args.episode) / "bundle.md"
    bundle.write_text("".join(parts), encoding="utf-8")
    sources_txt = episode_dir(args.episode) / "sources.txt"
    sources_txt.parent.mkdir(parents=True, exist_ok=True)
    sources_txt.write_text("\n".join(listed) + "\n", encoding="utf-8")

    words = len(bundle.read_text(encoding="utf-8").split())
    print(f"{bundle.relative_to(REPO)}: {len(listed)} sources, {words} words (~{int(words * 1.4)} tokens)")


if __name__ == "__main__":
    main()
