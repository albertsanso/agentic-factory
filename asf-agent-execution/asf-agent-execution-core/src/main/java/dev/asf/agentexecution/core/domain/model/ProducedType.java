package dev.asf.agentexecution.core.domain.model;

import java.util.Objects;

/**
 * The type and version of the artifact that an agent version reports as. A version that names none produces
 * {@link #DEFAULT}, the shape that every agent answered in before types existed.
 */
public record ProducedType(String type, String version) {

    public static final ProducedType DEFAULT = new ProducedType("report", "1.0.0");

    public ProducedType {
        Objects.requireNonNull(type, "type must not be null");
        Objects.requireNonNull(version, "version must not be null");
    }

    @Override
    public String toString() {
        return type + "@" + version;
    }
}
