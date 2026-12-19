package dev.asf.llmgateway.runtime;

import java.io.IOException;
import java.nio.file.Path;

/** Keys as {@code scripts/identities.sh} creates them, in a directory of a test. */
final class Identities {

    private Identities() {}

    /** The directory with the keys. */
    static Path in(Path directory) {
        try {
            var process = new ProcessBuilder(
                            "sh", Path.of("../../scripts/identities.sh").toAbsolutePath().toString(), "init")
                    .directory(directory.toFile())
                    .inheritIO()
                    .start();
            if (process.waitFor() != 0) {
                throw new IllegalStateException("identities.sh failed");
            }
            return directory.resolve(".asf");
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
