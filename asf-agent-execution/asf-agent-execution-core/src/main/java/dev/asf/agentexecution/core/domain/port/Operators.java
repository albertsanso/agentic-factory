package dev.asf.agentexecution.core.domain.port;

/** Which people decide about agent versions. */
@FunctionalInterface
public interface Operators {

    boolean isOperator(String user);
}
