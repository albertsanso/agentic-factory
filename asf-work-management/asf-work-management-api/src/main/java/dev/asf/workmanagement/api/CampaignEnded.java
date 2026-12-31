package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** A campaign ended: by a person, or with {@code actor} null because all its repositories had ended. For the audit journal: no workflow starts from it. */
public record CampaignEnded(UUID campaign, String actor, boolean cancelledWork) implements DomainEvent {}
