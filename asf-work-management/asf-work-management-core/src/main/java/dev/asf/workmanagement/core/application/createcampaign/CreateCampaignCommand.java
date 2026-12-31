package dev.asf.workmanagement.core.application.createcampaign;

import dev.asf.workmanagement.core.domain.model.Campaign;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A new campaign. Answers with its ID. */
public class CreateCampaignCommand extends DomainCommand {

    private final Campaign.Description description;
    private final String actor;

    public CreateCampaignCommand(Campaign.Description description, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.description = description;
        this.actor = actor;
    }

    public Campaign.Description description() {
        return description;
    }

    public String actor() {
        return actor;
    }
}
