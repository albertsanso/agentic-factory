package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;

/** A work item that an earlier iteration started, with what it had cost when it joined this one. */
public record CarriedWork(WorkItemId workItem, BigDecimal costUsd) {}
