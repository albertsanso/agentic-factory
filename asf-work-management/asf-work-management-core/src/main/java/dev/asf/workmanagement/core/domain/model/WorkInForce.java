package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;

/**
 * The version of a requirement whose slices start as soon as nothing holds them back. {@code iteration} is null in
 * continuous flow, and so is {@code workflow}: work follows the version that the project has then.
 */
public record WorkInForce(int version, Integer iteration, WorkflowRef workflow) {

    public static WorkInForce continuous(int version) {
        return new WorkInForce(version, null, null);
    }
}
