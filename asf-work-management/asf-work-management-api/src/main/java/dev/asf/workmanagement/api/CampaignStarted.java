package dev.asf.workmanagement.api;

import dev.asf.platform.kernel.DomainEvent;
import java.util.UUID;

/** Somebody started a campaign, which approves its brief. For the audit journal: no workflow starts from it. */
public record CampaignStarted(UUID campaign, String actor, int repositories, String briefSha256) implements DomainEvent {}
