package dev.asf.agentexecution.persistence.modelcall;

import java.math.BigDecimal;
import java.util.UUID;

/** The cost of the runs of one agent role of one work item; {@code unpriced} counts usages without a price. */
record RoleCostRow(UUID workItemId, String agentRole, BigDecimal costUsd, long unpriced) {}
