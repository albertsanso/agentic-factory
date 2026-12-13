package dev.asf.platform.kernel;

import java.util.UUID;

public record WorkItemId(UUID value) {

    public static WorkItemId parse(String value) {
        return new WorkItemId(UUID.fromString(value));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
