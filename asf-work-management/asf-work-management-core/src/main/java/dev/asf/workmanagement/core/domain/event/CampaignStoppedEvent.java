package dev.asf.workmanagement.core.domain.event;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.event.DomainEvent;

/** A campaign starts nothing more. {@code actor} is null if the factory stopped it. */
public class CampaignStoppedEvent extends DomainEvent {

    private final UUID campaign;
    private final String cause;
    private final int failed;
    private final int ended;
    private final String costUsd;
    private final String budgetUsd;
    private final String actor;

    private CampaignStoppedEvent(UUID campaign, String cause, int failed, int ended, String costUsd, String budgetUsd, String actor) {
        super(ZonedDateTime.now(), campaign.toString());
        this.campaign = campaign;
        this.cause = cause;
        this.failed = failed;
        this.ended = ended;
        this.costUsd = costUsd;
        this.budgetUsd = budgetUsd;
        this.actor = actor;
    }

    public static CampaignStoppedEvent of(UUID campaign, String cause, int failed, int ended, String costUsd, String budgetUsd, String actor) {
        return new CampaignStoppedEvent(campaign, cause, failed, ended, costUsd, budgetUsd, actor);
    }

    public UUID campaign() {
        return campaign;
    }

    public String cause() {
        return cause;
    }

    public int failed() {
        return failed;
    }

    public int ended() {
        return ended;
    }

    public String costUsd() {
        return costUsd;
    }

    public String budgetUsd() {
        return budgetUsd;
    }

    public String actor() {
        return actor;
    }
}
