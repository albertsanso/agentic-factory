package dev.asf.issuetracking.core.application.reportissue;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Brings the comments of one label in line with what is true now. */
public class ReportIssueCommand extends DomainCommand {

    private final TrackedRepository repository;
    private final String label;

    public ReportIssueCommand(TrackedRepository repository, String label) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.label = label;
    }

    public TrackedRepository repository() {
        return repository;
    }

    public String label() {
        return label;
    }
}
