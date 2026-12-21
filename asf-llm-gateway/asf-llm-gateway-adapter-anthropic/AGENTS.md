# asf-llm-gateway-adapter-anthropic

Calls Claude through the Anthropic Java SDK.

## Contents

- `AnthropicModelProvider`: implements `ModelProvider`

## Rules

- The only place that maps to vendor types (the runtime creates the client).
- Answers are streamed, the conversation is cached, and a refused request can fall back to another Claude model (beta). Thinking and tool calls before a fallback point are dropped.
- Answers and failures carry the usage of every attempt (`usage.iterations`, else `usage`). A stream that breaks off carries what it reported until then. The request asks for adaptive thinking with `display: summarized`, as the provider leaves the text out otherwise; the summary comes back in `ModelAnswer.reasoning`, from the blocks that count, and the blocks themselves go back unchanged. Never log content or credentials.
- An interrupt of the calling thread ends the call: the connection closes, nothing is retried, and the failure is one to try again with the interrupt flag set. It carries what Claude reported until then, which is nothing before the answer starts and only the first count of output tokens during it. No call is made on a thread that is already interrupted.
- Summaries use the compaction of the API at a threshold (beta), with a pause and own instructions. The edit is sent if the route names a size, or if the conversation already holds a summary: then with a trigger of 1,000,000 tokens, so that the summary keeps its effect (`asf.llm.compact-at-tokens` of 0, or a call without `mayCompact`). A `compaction` block decides the outcome, not the stop reason: with content `COMPACTED` (the text is the summary), without `NOT_COMPACTED`. Conversations are always sent in full.
- The output format applies to the summary too, so the instructions say where it goes.

## Dependencies

- Uses: `asf-llm-gateway-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-adapter-anthropic -am` (`AnthropicModelProviderTest`, against a local server).
