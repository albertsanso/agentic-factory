package dev.asf.quality.core.domain.model;

import java.util.List;

/**
 * One version of a suite of golden tasks for a role. {@code runs} is how often each task is run, {@code margin}
 * how many points the pass rate of a version may be below that of the version in use; {@code hash} identifies the
 * files that define it.
 */
public record Suite(String role, String name, String version, int runs, int margin, List<SuiteTask> tasks, String hash) {

    public Suite {
        tasks = List.copyOf(tasks);
    }

    public SuiteRef ref() {
        return new SuiteRef(name, version, runs, margin);
    }

    @Override
    public String toString() {
        return role + "/" + name + "@" + version;
    }
}
