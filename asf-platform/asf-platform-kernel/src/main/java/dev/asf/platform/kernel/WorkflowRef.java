package dev.asf.platform.kernel;

/** One version of a workflow definition, written as {@code simple@1.0.0}. */
public record WorkflowRef(String name, String version) {

    public WorkflowRef {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("The name of a workflow must not be empty");
        }
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("The version of a workflow must not be empty");
        }
    }

    @Override
    public String toString() {
        return name + "@" + version;
    }
}
