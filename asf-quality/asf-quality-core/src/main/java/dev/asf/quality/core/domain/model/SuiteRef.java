package dev.asf.quality.core.domain.model;

/** A suite version that an evaluation ran, with what its comparison needs. */
public record SuiteRef(String name, String version, int runs, int margin) {

    /** The key by which two evaluations are on the same suite version. */
    public String key() {
        return name + "@" + version;
    }
}
