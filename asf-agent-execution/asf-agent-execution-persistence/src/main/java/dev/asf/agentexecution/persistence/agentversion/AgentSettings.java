package dev.asf.agentexecution.persistence.agentversion;

import dev.asf.agentexecution.core.domain.model.AgentRule;
import dev.asf.agentexecution.core.domain.model.ProducedType;
import java.util.List;

/**
 * The form of the {@code settings} column. Stored versions are read for as long as work uses them; one stored
 * before artifact types has no {@code produces}, which counts as the default type.
 */
record AgentSettings(List<String> tools, int callLimit, List<AgentRule> rules, ProducedType produces) {}
