package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.ApprovedBrief;
import dev.asf.workmanagement.core.domain.model.CampaignLink;

/** What a work item of a campaign was asked for. */
public record WorkItemBrief(CampaignLink link, ApprovedBrief brief) {}
