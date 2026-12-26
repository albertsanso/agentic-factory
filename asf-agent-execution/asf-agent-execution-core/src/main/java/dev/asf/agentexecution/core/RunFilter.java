package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RunPurpose;
import dev.asf.agentexecution.core.domain.model.RunStatus;

/** Which runs a list holds. What is null does not filter. */
public record RunFilter(String agentRole, RunStatus status, String repository, RunPurpose purpose) {}
