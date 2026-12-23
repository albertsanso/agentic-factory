package dev.asf.quality.core;

import java.util.List;
import java.util.Map;

/**
 * A suite version as its files declare it: the settings are what was read of {@code suite.yaml} and of each
 * {@code task.yaml}, and {@code hidden} holds the files of the test by their path in the repository.
 */
public record DeclaredSuite(
        String folder,
        String role,
        String suite,
        String version,
        Object settings,
        List<DeclaredTask> tasks,
        String contentHash) {

    public record DeclaredTask(String folder, String name, Object settings, Map<String, byte[]> hidden) {}
}
