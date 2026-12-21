package dev.asf.execution.runtime;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;

/** Starts that must fail. */
class ChangeSizeSettingsTest {

    @TempDir
    static Path directory;

    @ParameterizedTest
    @ValueSource(strings = {"0", "101MB"})
    void doesNotStartWithALimitOutsideItsBounds(String value) {
        var keys = Identities.in(directory).resolve("public-keys");

        assertThatThrownBy(() -> new SpringApplicationBuilder(ExecutionApplication.class)
                        .run(
                                "--server.port=0",
                                "--management.server.port=0",
                                "--asf.sandbox.container-cli=false",
                                "--asf.service-public-keys-dir=" + keys,
                                "--asf.max-change-size=" + value)
                        .close())
                .hasStackTraceContaining("asf.max-change-size (ASF_MAX_CHANGE_SIZE) must be between 1KB and 100MB");
    }
}
