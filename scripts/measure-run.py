#!/usr/bin/env python3
"""Counts the tool calls and input tokens of a run, in all and before its first edit.

usage: measure-run.py transcript.json tokens.tsv

transcript.json is the answer of GET /runs/<run id>/transcript. tokens.tsv holds one line per model call of
the run, "<call id> <tab> <input tokens>"; docs/verification.md has the query that writes it.
"""

import json
import sys

# A file that a command changes is not seen here: check the commands of a run before the first of these.
EDITS = {"write_file", "edit_file"}


def main(transcript_file, tokens_file):
    with open(transcript_file, encoding="utf-8") as file:
        transcript = json.load(file)
    with open(tokens_file, encoding="utf-8") as file:
        tokens = dict(line.split() for line in file if line.strip())
    print("attempt\tmeasured\tmodel calls\ttool calls\tinput tokens")
    for attempt in transcript["attempts"]:
        entries = attempt["entries"]
        calls = tools = spent = 0
        before_edit = None
        for entry in entries:
            content = entry["content"]
            if content is None:
                sys.exit(f"attempt {attempt['attempt']}: an entry has no content: {entry['omitted']}")
            if entry["callId"] not in tokens:
                sys.exit(f"attempt {attempt['attempt']}: no tokens for call {entry['callId']}")
            calls += 1
            # The call that asks for the first edit is still spent on finding the way to it.
            spent += int(tokens[entry["callId"]])
            for call in (content["answer"] or {}).get("toolCalls", []):
                if before_edit is None and call["name"] in EDITS:
                    before_edit = (calls, tools, spent)
                tools += 1
        print(f"{attempt['attempt']}\tin all\t{calls}\t{tools}\t{spent}")
        if before_edit is not None:
            print(f"{attempt['attempt']}\tbefore first edit\t" + "\t".join(map(str, before_edit)))


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(*sys.argv[1:])
