package dev.asf.quality.scanner;

import java.util.List;

/**
 * What the scanners found, as facts: the control plane judges them. The section of a check that was not asked for, or
 * whose tool failed, is absent, so that a failure is never read as an empty result. No value of a secret and no line
 * of a file is in it.
 */
record Document(
        int format,
        String vulnerabilityData,
        List<Failure> failed,
        List<Secret> secrets,
        List<Code> code,
        List<Vulnerability> vulnerabilities,
        Dependencies dependencies,
        List<String> unread,
        List<String> unparsed) {

    /** The version of this form. */
    static final int FORMAT = 1;

    record Failure(String tool, String reason) {}

    record Secret(String rule, String path, int line) {}

    /** {@code severity} is that of the tool: {@code ERROR}, {@code WARNING} or {@code INFO}. */
    record Code(String rule, String severity, String category, String weakness, String path, int line) {}

    /** {@code severity} is {@code critical}, {@code high}, {@code medium}, {@code low} or {@code unknown}. */
    record Vulnerability(String path, String ecosystem, String name, String version, String id, String severity) {}

    /** What the build files name, before and after the change. */
    record Dependencies(List<Dependency> base, List<Dependency> change) {}

    /**
     * {@code source} is the host that the package comes from, {@code git}, {@code file}, or empty if it cannot be told;
     * {@code version} and {@code licence} are empty if unknown.
     */
    record Dependency(String path, String ecosystem, String name, String version, String source, String licence) {}
}
