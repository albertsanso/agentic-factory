package dev.asf.agentexecution.persistence.modelcall;

import java.math.BigDecimal;

/** {@code costUsd} is null if no usage had a cost; {@code unpriced} counts those without one. */
record CostRow(BigDecimal costUsd, long unpriced) {}
