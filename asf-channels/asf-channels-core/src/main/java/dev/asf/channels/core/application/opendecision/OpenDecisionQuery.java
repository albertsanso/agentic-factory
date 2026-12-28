package dev.asf.channels.core.application.opendecision;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Somebody with the chat account {@code account} wants to decide a gate. Answers with a {@code DecisionOpening}. */
public class OpenDecisionQuery extends DomainQuery {

    private final String account;
    private final UUID gateId;

    public OpenDecisionQuery(String account, UUID gateId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.account = account;
        this.gateId = gateId;
    }

    public String account() {
        return account;
    }

    public UUID gateId() {
        return gateId;
    }
}
