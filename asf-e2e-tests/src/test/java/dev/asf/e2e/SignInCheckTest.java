package dev.asf.e2e;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SignInCheckTest {

    private HttpServer api;

    /** Knows one model and, like the real API, refuses a request without a credential. */
    @BeforeEach
    void start() throws IOException {
        api = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        api.createContext("/v1/models/claude-opus-5-5", exchange -> {
            try (exchange) {
                var signedIn = exchange.getRequestHeaders().containsKey("Authorization");
                var bytes = (signedIn
                                ? """
                                  {"type": "model", "id": "claude-opus-5-5", "display_name": "Claude Opus 5.5",
                                   "created_at": "2026-01-01T00:00:00Z"}"""
                                : """
                                  {"type": "error", "error": {"type": "authentication_error",
                                   "message": "a credential is required"}}""")
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(signedIn ? 200 : 401, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        api.start();
    }

    @AfterEach
    void stop() {
        api.stop(0);
    }

    @Test
    void passesWithACredential() {
        assertThatCode(() -> SignInCheck.require(() -> client().apiKey("test").build()))
                .doesNotThrowAnyException();
    }

    @Test
    void saysHowToSignInWithoutACredential() {
        assertThatThrownBy(() -> SignInCheck.require(() -> client().build()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No working credentials")
                .hasMessageContaining("ant auth login")
                .hasMessageContaining("ANTHROPIC_API_KEY")
                .hasMessageContaining("a credential is required");
    }

    private AnthropicOkHttpClient.Builder client() {
        return AnthropicOkHttpClient.builder()
                .baseUrl("http://127.0.0.1:" + api.getAddress().getPort())
                .maxRetries(0);
    }
}
