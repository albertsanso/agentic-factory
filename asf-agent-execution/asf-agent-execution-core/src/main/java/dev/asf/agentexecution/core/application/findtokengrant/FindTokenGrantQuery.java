package dev.asf.agentexecution.core.application.findtokengrant;

import dev.asf.agentexecution.core.TokenGrant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with {@link TokenGrant}, or fails if the token is unknown or its claim has ended. */
public class FindTokenGrantQuery extends DomainQuery {

    private final String token;

    public FindTokenGrantQuery(String token) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.token = token;
    }

    public String token() {
        return token;
    }
}
