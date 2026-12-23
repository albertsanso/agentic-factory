package dev.asf.quality.core.application.requestevaluation;

import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Evaluates a version, and the released one if it has no score on the same suites. Answers with the IDs. */
public class RequestEvaluationCommand extends DomainCommand {

    private final String role;
    private final String version;
    private final BigDecimal limitUsd;
    private final String actor;

    public RequestEvaluationCommand(String role, String version, BigDecimal limitUsd, String actor) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
        this.limitUsd = limitUsd;
        this.actor = actor;
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    public BigDecimal limitUsd() {
        return limitUsd;
    }

    public String actor() {
        return actor;
    }
}
