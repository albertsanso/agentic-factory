package dev.asf.agentexecution.persistence.modelcall;

import java.math.BigDecimal;
import java.util.UUID;

/** A {@link CostRow} for one of several work items. */
record WorkItemCostRow(UUID workItemId, BigDecimal costUsd, long unpriced) {}
