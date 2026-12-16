package dev.asf.llmgateway.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.backends.AnthropicBackend;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;

class CredentialsTest {

    @Test
    void isUpWithAKeyOrAToken() {
        assertThat(status(AnthropicBackend.builder().apiKey("test-key").build())).isEqualTo(Status.UP);
        assertThat(status(AnthropicBackend.builder().authToken("test-token").build())).isEqualTo(Status.UP);
    }

    @Test
    void isDownWithout() {
        assertThat(status(AnthropicBackend.builder().build())).isEqualTo(Status.DOWN);
    }

    @Test
    void canStillAskTheSdkForAProfile() throws NoSuchMethodException {
        assertThat(Credentials.resolver()).isNotNull();
    }

    private static Status status(AnthropicBackend backend) {
        return new Credentials(backend).health().getStatus();
    }
}
