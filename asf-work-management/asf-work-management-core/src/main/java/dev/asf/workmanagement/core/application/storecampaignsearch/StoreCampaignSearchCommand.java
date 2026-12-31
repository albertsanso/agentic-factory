package dev.asf.workmanagement.core.application.storecampaignsearch;

import dev.asf.workmanagement.core.SearchAnswer;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** What the search of a claimed repository found. */
public class StoreCampaignSearchCommand extends DomainCommand {

    private final UUID campaign;
    private final String repository;
    private final int criterionRevision;
    private final int attempt;
    private final SearchAnswer answer;

    public StoreCampaignSearchCommand(UUID campaign, String repository, int criterionRevision, int attempt, SearchAnswer answer) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.repository = repository;
        this.criterionRevision = criterionRevision;
        this.attempt = attempt;
        this.answer = answer;
    }

    public UUID campaign() {
        return campaign;
    }

    public String repository() {
        return repository;
    }

    public int criterionRevision() {
        return criterionRevision;
    }

    public int attempt() {
        return attempt;
    }

    public SearchAnswer answer() {
        return answer;
    }
}
