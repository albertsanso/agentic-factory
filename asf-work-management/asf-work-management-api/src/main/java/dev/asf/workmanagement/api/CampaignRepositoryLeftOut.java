package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** Somebody left a waiting repository out of a campaign. For the audit journal: no workflow starts from it. */
public record CampaignRepositoryLeftOut(UUID campaign, String repository, String actor) implements DomainEvent {}
