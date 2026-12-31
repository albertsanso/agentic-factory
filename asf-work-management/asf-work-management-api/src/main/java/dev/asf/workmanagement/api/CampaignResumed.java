package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** Somebody resumed a stopped campaign. For the audit journal: no workflow starts from it. */
public record CampaignResumed(UUID campaign, String actor, int excused) implements DomainEvent {}
