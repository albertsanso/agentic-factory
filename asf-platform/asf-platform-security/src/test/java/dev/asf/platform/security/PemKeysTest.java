package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PemKeysTest {

    @TempDir
    Path directory;

    @Test
    void acceptsBothKeysOfAFileWithTwo() throws IOException {
        var old = Keys.generate();
        var replacement = Keys.generate();
        Keys.write(directory.resolve("agent-worker.pub"), old.publicPem() + replacement.publicPem());

        var verifier = new TokenVerifier(
                PemKeys.publicKeys(directory, Set.of(ServiceName.AGENT_WORKER)),
                ServiceName.LLM_GATEWAY,
                Clock.systemUTC());

        for (var keys : new Keys[] {old, replacement}) {
            var token = new TokenIssuer(ServiceName.AGENT_WORKER, keys.privateKey(), Clock.systemUTC())
                    .issue(ServiceName.LLM_GATEWAY);
            assertThat(verifier.verify(token.value())).isEqualTo(ServiceName.AGENT_WORKER);
        }
    }

    @Test
    void namesAMissingFile() {
        var file = directory.resolve("agent-worker.key");

        assertThatThrownBy(() -> PemKeys.privateKey(file))
                .isInstanceOf(KeyFileException.class)
                .hasMessageContaining(file.toString(), "missing");
        assertThatThrownBy(() -> PemKeys.publicKeys(directory, Set.of(ServiceName.TOOL_GATEWAY)))
                .isInstanceOf(KeyFileException.class)
                .hasMessageContaining(directory.resolve("tool-gateway.pub").toString());
    }

    @Test
    void namesAFileThatCannotBeRead() throws IOException {
        // A directory cannot be read as a file, whoever runs the test.
        var file = Files.createDirectory(directory.resolve("control-plane.key"));

        assertThatThrownBy(() -> PemKeys.privateKey(file))
                .isInstanceOf(KeyFileException.class)
                .hasMessageContaining(file.toString(), "cannot be read");
    }

    @Test
    void namesAFileWithoutASuitableKey() throws IOException {
        var empty = Keys.write(directory.resolve("empty.pub"), "");
        var otherCurve = Keys.write(directory.resolve("other.key"), Keys.generate("secp384r1").privatePem());
        var publicKey = Keys.write(directory.resolve("public.key"), Keys.generate().publicPem());

        assertThatThrownBy(() -> PemKeys.publicKeys(empty)).hasMessageContaining(empty.toString(), "no public key");
        assertThatThrownBy(() -> PemKeys.privateKey(otherCurve)).hasMessageContaining(otherCurve.toString(), "P-256");
        assertThatThrownBy(() -> PemKeys.privateKey(publicKey)).hasMessageContaining(publicKey.toString());
    }
}
