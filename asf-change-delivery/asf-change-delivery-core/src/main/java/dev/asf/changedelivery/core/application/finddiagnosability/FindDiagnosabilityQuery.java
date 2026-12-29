package dev.asf.changedelivery.core.application.finddiagnosability;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code DiagnosabilityCheck}. */
public class FindDiagnosabilityQuery extends DomainQuery {

    private final String repository;
    private final int number;

    public FindDiagnosabilityQuery(String repository, int number) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.number = number;
    }

    public String repository() {
        return repository;
    }

    public int number() {
        return number;
    }
}
