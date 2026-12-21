package dev.asf.controlplane;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * The shipped versions of {@code simple} with a Coder and a Tester only, for tests that play those two by hand. The
 * review stages and checks of {@code 1.2.0} are covered by {@code VerificationSliceTest} and the end-to-end tests.
 */
final class TwoStageWorkflows {

    private TwoStageWorkflows() {}

    /** A folder below {@code directory} that holds the two versions. */
    static String in(Path directory) {
        try {
            var workflows = Files.createDirectories(directory.resolve("two-stage-workflows"));
            for (var file : List.of("simple-1.0.0.yaml", "simple-1.1.0.yaml")) {
                if (!Files.exists(workflows.resolve(file))) {
                    Files.copy(Path.of("../config/workflows", file), workflows.resolve(file));
                }
            }
            return workflows.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
