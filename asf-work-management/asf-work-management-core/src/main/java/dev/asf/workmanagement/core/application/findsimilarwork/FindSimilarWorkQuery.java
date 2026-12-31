package dev.asf.workmanagement.core.application.findsimilarwork;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/**
 * Answers with the open work that asks for the same as an intent of {@code user} with this {@code text} would, or fails
 * with the {@code IntentRejection} that the intent would get for its repository.
 */
public class FindSimilarWorkQuery extends DomainQuery {

    private final String user;
    private final String repository;
    private final String text;

    public FindSimilarWorkQuery(String user, String repository, String text) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.user = user;
        this.repository = repository;
        this.text = text;
    }

    public String user() {
        return user;
    }

    public String repository() {
        return repository;
    }

    public String text() {
        return text;
    }
}
