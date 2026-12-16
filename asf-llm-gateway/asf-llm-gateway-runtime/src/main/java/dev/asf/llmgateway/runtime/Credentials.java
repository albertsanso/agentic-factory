package dev.asf.llmgateway.runtime;

import com.anthropic.backends.AnthropicBackend;
import com.anthropic.client.okhttp.OkHttpClient;
import java.lang.reflect.Method;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;

/**
 * Whether there is something to authenticate to Claude with: an API key, a token, or a profile of
 * {@code ant auth login}. Nothing is sent, so it does not tell whether Claude accepts it. Found out once, as the
 * process reads its credentials when it starts.
 */
final class Credentials implements HealthIndicator {

    private final boolean loaded;

    Credentials(AnthropicBackend backend) {
        this.loaded = backend.apiKey().isPresent() || backend.authToken().isPresent() || profile(backend);
    }

    /**
     * The SDK offers no public way to ask for a profile, so this calls the method with which it resolves one, by
     * reflection as Java does not see it otherwise. {@code CredentialsTest} fails if an upgrade changes it.
     */
    private static boolean profile(AnthropicBackend backend) {
        try (var http = OkHttpClient.builder().backend(backend).build()) {
            return resolver().invoke(backend, http) != null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            // Also a profile that cannot be read: the process could not call Claude with it.
            return false;
        }
    }

    static Method resolver() throws NoSuchMethodException {
        return AnthropicBackend.class.getMethod(
                "resolveCredentials$anthropic_java_core", com.anthropic.core.http.HttpClient.class);
    }

    @Override
    public Health health() {
        return loaded ? Health.up().build() : Health.down().build();
    }
}
