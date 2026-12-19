#!/usr/bin/env python3
"""Cut a code excerpt from a repository file as it is at a commit, never as a model wrote it.

    python3 docs/video/tools/excerpt.py path/to/File.java 40-62 [--commit HEAD]

assemble.py calls excerpt() for every code visual; run this by hand to choose line ranges.
"""

from __future__ import annotations

import argparse

from common import commit_of, fail, file_at, parse_lines


def excerpt(path: str, lines: str, commit: str) -> dict:
    content = file_at(path, commit)
    if content is None:
        fail(f"'{path}' does not exist at {commit[:9]}")
    all_lines = content.splitlines()
    first, last = parse_lines(lines)
    if not 1 <= first <= last <= len(all_lines):
        fail(f"lines {lines} of '{path}' are outside 1-{len(all_lines)}")
    chosen = all_lines[first - 1:last]
    indent = min((len(line) - len(line.lstrip()) for line in chosen if line.strip()), default=0)
    return {
        "file": path,
        "commit": commit,
        "first": first,
        "last": last,
        "language": path.rsplit(".", 1)[-1],
        "lines": [line[indent:] for line in chosen],
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("path")
    parser.add_argument("lines")
    parser.add_argument("--commit", default="HEAD")
    args = parser.parse_args()
    cut = excerpt(args.path, args.lines, commit_of(args.commit))
    print(f"{cut['file']} @ {cut['commit'][:9]}")
    for number, line in enumerate(cut["lines"], start=cut["first"]):
        print(f"{number:5}  {line}")


if __name__ == "__main__":
    main()
