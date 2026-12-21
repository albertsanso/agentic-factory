# Proposal

## Why

Each step sends the whole conversation again, so a long run pays more for every further step and works with ever more material that no longer matters. With the default budget of 6 US dollars, a run that adds 10,000 tokens per step stops after about 50 steps, and its work is lost.

## What Changes

- Shorten a conversation when it reaches a configured size, 150,000 tokens by default: a summary written by the model takes the place of the earlier turns.
- Keep the rules and the task word for word, and the decisions and open points in the summary.
- Continue with the full conversation when no summary can be had.
- Record the shortening in the transcript of the attempt: an entry holds the summary and says which turns it replaced, and those turns stay in the transcript.

The limit of 100 model calls per run stays as it is; a shortening counts as one of them. The context window of the current models (1,000,000 tokens) is not what ends runs today: the budget or the limit of calls comes first.

## Capabilities

### New Capabilities

- `conversation-compaction`: keeping long agent conversations short enough to be affordable and focused

### Modified Capabilities

- `run-transcripts`: transcripts show where a conversation was shortened, and with what

## Impact

- **Affected:** `Agent` in `asf-agent-worker-core`; `CompletionRequest` and `Completion` in `asf-llm-gateway-api`; `asf-llm-gateway-core`, `-adapter-anthropic`, `-rest-api`, `-client` and `-runtime` (new setting). No change to the database.
- **External:** uses the compaction of the Claude API at a token threshold, which is in beta.
- **Roadmap phase:** 1
- **Depends on:** `keep-agent-transcripts`
- **Before the code:** a small billed test has to show that writing a summary reads the prompt cache. The saving depends on it; see [design.md](design.md).
