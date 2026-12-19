# asf-llm-gateway-adapter-anthropic

Calls Claude through the Anthropic Java SDK.

## Contents

- `AnthropicModelProvider`: implements `ModelProvider`

## Rules

- The only place that maps to vendor types (the runtime creates the client).
- Answers are streamed, the conversation is cached, and a refused request can fall back to another Claude model (beta). Thinking and tool calls before a fallback point are dropped.
- Answers and failures carry the usage of every attempt (`usage.iterations`, else `usage`). A stream that breaks off carries what it reported until then. The request asks for adaptive thinking with `display: summarized`, as the provider leaves the text out otherwise; the summary comes back in `ModelAnswer.reasoning`, from the blocks that count, and the blocks themselves go back unchanged. Never log content or credentials.

## Dependencies

- Uses: `asf-llm-gateway-core`
- Used by: `asf-llm-gateway-runtime`

## Tests

`./mvnw test -pl asf-llm-gateway/asf-llm-gateway-adapter-anthropic -am` (`AnthropicModelProviderTest`, against a local server).
