package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import java.util.List;

/** The form of the {@code settings} column. Stored versions are read for as long as work uses them. */
record AgentSettings(List<String> tools, int callLimit, List<AgentRule> rules) {}
