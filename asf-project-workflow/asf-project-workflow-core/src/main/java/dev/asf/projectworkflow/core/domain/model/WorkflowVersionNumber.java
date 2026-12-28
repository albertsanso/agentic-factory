package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import java.util.List;

/**
 * The numbers of versions that people publish in the portal. Their last part is {@link #FIRST_OF_PORTAL} or more, which
 * definition files cannot use, so that a version that arrives in a file never has the number of one from the portal.
 */
public final class WorkflowVersionNumber {

    public static final int FIRST_OF_PORTAL = 1000;

    private WorkflowVersionNumber() {}

    public static boolean isOfPortal(String version) {
        return new java.math.BigInteger(version.substring(version.lastIndexOf('.') + 1))
                        .compareTo(java.math.BigInteger.valueOf(FIRST_OF_PORTAL))
                >= 0;
    }

    /**
     * The number of a version of {@code name} that is based on {@code base}: {@code 2.0.1000} for one of the same
     * workflow as {@code 2.0.0}, or the next of 2.0 that is free, and {@code 1.0.1000} for a workflow of its own.
     * {@code taken} are the versions of the workflow that exist.
     */
    public static String next(WorkflowRef base, String name, List<String> taken) {
        var prefix = base.name().equals(name)
                ? base.version().substring(0, base.version().lastIndexOf('.') + 1)
                : "1.0.";
        var highest = taken.stream()
                .filter(version -> version.startsWith(prefix))
                .mapToLong(version -> Long.parseLong(version.substring(prefix.length())))
                .max()
                .orElse(-1);
        return prefix + Math.max(FIRST_OF_PORTAL, highest + 1);
    }
}
