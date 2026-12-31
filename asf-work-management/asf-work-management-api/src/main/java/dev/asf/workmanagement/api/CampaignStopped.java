package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** A campaign starts nothing more. {@code actor} is null if the factory stopped it. For the audit journal: no workflow starts from it. */
public record CampaignStopped(UUID campaign, String cause, int failed, int ended, String costUsd, String budgetUsd, String actor) implements DomainEvent {}
