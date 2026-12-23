package dev.asf.quality.core.domain.port;

import java.util.Optional;

/** The hashes of the published suite versions. They are only added. */
public interface SuiteVersions {

    Optional<String> hash(String role, String suite, String version);

    void add(String role, String suite, String version, String hash);
}
