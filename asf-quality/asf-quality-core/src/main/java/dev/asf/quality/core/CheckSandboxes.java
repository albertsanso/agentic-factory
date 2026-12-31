package dev.asf.quality.core;

import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * The sandboxes that the checks of one attempt of a verification may create. Their IDs follow from the verification,
 * so that whoever finds an attempt lost can remove them without knowing how far it got.
 */
public final class CheckSandboxes {

    static final String SCAN = "scan";
    static final String FIND = "find";
    static final String COVERAGE_BASE = "coverage/base";
    static final String COVERAGE_CHANGE = "coverage/change";
    static final String END_TO_END_BASE = "end-to-end/base";
    static final String END_TO_END_CHANGE = "end-to-end/change";

    private CheckSandboxes() {}

    static SandboxId id(UUID verification, String what, int attempt) {
        return new SandboxId(
                new RunId(UUID.nameUUIDFromBytes((verification + "/" + what).getBytes(StandardCharsets.UTF_8))),
                attempt);
    }

    public static List<SandboxId> of(UUID verification, int attempt) {
        return List.of(
                id(verification, SCAN, attempt),
                id(verification, COVERAGE_BASE, attempt),
                id(verification, COVERAGE_CHANGE, attempt),
                id(verification, END_TO_END_BASE, attempt),
                id(verification, END_TO_END_CHANGE, attempt));
    }
}
