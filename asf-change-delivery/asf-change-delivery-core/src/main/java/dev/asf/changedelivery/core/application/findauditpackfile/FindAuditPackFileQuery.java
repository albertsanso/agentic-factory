package dev.asf.changedelivery.core.application.findauditpackfile;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with the bytes of one file of a pack, so that a download holds one file at a time. */
public class FindAuditPackFileQuery extends DomainQuery {

    private final UUID pack;
    private final String name;

    public FindAuditPackFileQuery(UUID pack, String name) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.pack = pack;
        this.name = name;
    }

    public UUID pack() {
        return pack;
    }

    public String name() {
        return name;
    }
}
