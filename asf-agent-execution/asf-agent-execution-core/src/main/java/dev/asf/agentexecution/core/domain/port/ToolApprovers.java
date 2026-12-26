package dev.asf.agentexecution.core.domain.port;

/** Which people have the approver role {@code security}, who decide about external tools. */
@FunctionalInterface
public interface ToolApprovers {

    boolean isToolApprover(String user);
}
