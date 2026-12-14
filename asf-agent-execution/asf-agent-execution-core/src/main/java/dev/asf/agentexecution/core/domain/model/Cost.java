package dev.asf.agentexecution.core.domain.model;

import java.math.BigDecimal;

/** {@code usd} adds up the known costs; {@code complete} is false if an attempt of a model call had none. */
public record Cost(BigDecimal usd, boolean complete) {}
