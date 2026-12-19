#!/usr/bin/env python3
"""Step 3: check that a script cites only what exists.

    python3 docs/video/tools/check_citations.py ep01 [--commit HEAD]

Errors (exit 1):
  - a cited path, change or class does not exist at the commit
  - a cited or shown line range runs past the end of its file
  - a code visual highlights a line outside its excerpt
  - a diagram source is missing, or a turn shows a node the diagram does not have
Warnings: long factual turns with no citation.

Citations in a turn's `cites`:
  path/to/file            a file or directory of the repository
  path/to/File.java:40-62 lines of a file
  change:<id>             an OpenSpec change, archived (with or without its date) or active
  class:Name              a Java class, record, interface or enum
"""

from __future__ import annotations

import argparse
import re

from common import REPO, change_dir, commit_of, episode_dir, file_at, git, parse_lines, script, turns

NODE_ID = re.compile(r"^[A-Za-z][A-Za-z0-9]*$")
MERMAID_NODE = re.compile(r"^\s*(?:subgraph\s+)?([A-Za-z][A-Za-z0-9_]*)\s*(?:[\[\(\{>]|$)", re.M)
UNCITED_WORDS = 25


class Checker:
    def __init__(self, episode_id: str, commit: str):
        self.episode_id = episode_id
        self.commit = commit
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.tree = set(git("ls-tree", "-r", "--name-only", commit).splitlines())
        self.dirs = {str(p) for path in self.tree for p in _parents(path)}

    def error(self, where: str, message: str) -> None:
        self.errors.append(f"{where}: {message}")

    def lines_of(self, path: str) -> int | None:
        content = file_at(path, self.commit)
        return None if content is None else len(content.splitlines())

    def cite(self, where: str, citation: str) -> None:
        if citation.startswith("change:"):
            if change_dir(citation.removeprefix("change:")) is None:
                self.error(where, f"no OpenSpec change '{citation.removeprefix("change:")}'")
            return
        if citation.startswith("class:"):
            name = citation.removeprefix("class:")
            pattern = rf"\b(class|record|interface|enum)\s+{re.escape(name)}\b"
            if not self._grep_ok(pattern):
                self.error(where, f"no Java type '{name}' at {self.commit[:9]}")
            return
        path, _, lines = citation.partition(":")
        path = path.rstrip("/")
        if path not in self.tree and path not in self.dirs:
            self.error(where, f"'{path}' does not exist at {self.commit[:9]}")
            return
        if lines:
            self.range(where, path, lines)

    def _grep_ok(self, pattern: str) -> bool:
        import subprocess
        return subprocess.run(
            ["git", "-C", str(REPO), "grep", "-q", "-E", pattern, self.commit, "--", "*.java"]
        ).returncode == 0

    def range(self, where: str, path: str, spec: str) -> tuple[int, int] | None:
        total = self.lines_of(path)
        if total is None:
            self.error(where, f"'{path}' is not a file at {self.commit[:9]}")
            return None
        first, last = parse_lines(spec)
        if not 1 <= first <= last <= total:
            self.error(where, f"lines {spec} of '{path}' are outside 1-{total}")
            return None
        return first, last

    def check(self) -> None:
        data = script(self.episode_id)
        for segment in data["segments"]:
            where = f"segment '{segment['id']}'"
            visual = segment.get("visual", {})
            excerpt = None
            nodes: set[str] = set()
            if visual.get("type") == "code":
                excerpt = self.range(where, visual["file"], visual["lines"])
            if visual.get("type") == "diagram":
                nodes = self.diagram(where, visual["src"])
            for index, turn in enumerate(segment.get("turns", []), start=1):
                at = f"{where}, turn {index}"
                for citation in turn.get("cites", []):
                    self.cite(at, citation)
                for line in turn.get("highlight", []):
                    if excerpt and not excerpt[0] <= line <= excerpt[1]:
                        self.error(at, f"highlights line {line}, outside the excerpt {visual['lines']}")
                for node in turn.get("show", []) + turn.get("focus", []):
                    if nodes and node not in nodes:
                        self.error(at, f"diagram {visual['src']} has no node '{node}'")
                if not turn.get("cites") and turn["speaker"] == "A" and len(turn["text"].split()) > UNCITED_WORDS:
                    self.warnings.append(f"{at}: {len(turn['text'].split())} words and no citation")

    def diagram(self, where: str, src: str) -> set[str]:
        path = episode_dir(self.episode_id) / src
        if not path.is_file():
            self.error(where, f"diagram source '{src}' does not exist")
            return set()
        text = path.read_text(encoding="utf-8")
        found = {m for m in MERMAID_NODE.findall(text)} - {"flowchart", "graph", "direction", "end", "classDef", "class", "style", "linkStyle"}
        for node in found:
            if not NODE_ID.match(node):
                self.error(where, f"node id '{node}' in {src} must be letters and digits only, for the reveal to find it")
        return found


def _parents(path: str):
    parts = path.split("/")[:-1]
    for i in range(1, len(parts) + 1):
        yield "/".join(parts[:i])


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("episode")
    parser.add_argument("--commit", default="HEAD")
    args = parser.parse_args()

    checker = Checker(args.episode, commit_of(args.commit))
    checker.check()
    for warning in checker.warnings:
        print(f"warning: {warning}")
    for error in checker.errors:
        print(f"error: {error}")
    count = sum(1 for _ in turns(script(args.episode)))
    print(f"{args.episode}: {count} turns checked at {checker.commit[:9]}, "
          f"{len(checker.errors)} errors, {len(checker.warnings)} warnings")
    raise SystemExit(1 if checker.errors else 0)


if __name__ == "__main__":
    main()
