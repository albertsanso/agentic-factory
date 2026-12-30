package dev.asf.changedelivery.core.domain.event;

import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

/** The commits of a draft are to be read. */
public class ReleaseRequestedEvent extends DomainEvent {

    private final String project;
    private final int number;

    private ReleaseRequestedEvent(String project, int number) {
        super(ZonedDateTime.now(), project + "/" + number);
        this.project = project;
        this.number = number;
    }

    public static ReleaseRequestedEvent of(String project, int number) {
        return new ReleaseRequestedEvent(project, number);
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }
}
