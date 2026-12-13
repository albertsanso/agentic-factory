package dev.asf.e2e;

import com.anthropic.client.AnthropicClient;
import java.util.function.Supplier;

/**
 * Fails before anything starts when the LLM gateway would have no working credentials. It asks the API about
 * a model, which costs nothing and needs the same credentials as a message.
 */
final class SignInCheck {

    private SignInCheck() {}

    static void require(Supplier<AnthropicClient> client) {
        try (var opened = new Opened(client.get())) {
            opened.client().models().retrieve("claude-opus-5-5");
        } catch (RuntimeException e) {
            throw new IllegalStateException(
                    """
                    No working credentials for the Claude API. Sign in with `ant auth login`, or set \
                    ANTHROPIC_API_KEY; see "Smoke test" in README.md. Nothing was started and nothing was spent.
                    The check failed with: %s"""
                            .formatted(e.getMessage()),
                    e);
        }
    }

    /** The client is not {@link AutoCloseable} itself. */
    private record Opened(AnthropicClient client) implements AutoCloseable {

        @Override
        public void close() {
            client.close();
        }
    }
}
