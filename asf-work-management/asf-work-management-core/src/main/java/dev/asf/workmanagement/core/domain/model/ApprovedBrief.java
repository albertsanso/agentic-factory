package dev.asf.workmanagement.core.domain.model;

import java.time.Instant;

/** The brief of a started campaign, which its start approved. */
public record ApprovedBrief(Brief brief, String approvedBy, Instant approvedAt) {}
