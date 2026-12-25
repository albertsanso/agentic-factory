package dev.asf.agentexecution.core.application.startcanary;

import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Gives a version of a role the new work of some repositories. Answers with the ID of the canary, or fails with a
 * {@code CanaryRejection}, having changed nothing. {@code repositories}, {@code limitUsd} and {@code reason} may be null.
 */
public class StartCanaryCommand extends DomainCommand {

    private final String role;
    private final String version;
    private final List<String> repositories;
    private final BigDecimal limitUsd;
    private final String actor;
    private final String reason;

    public StartCanaryCommand(
            String role,
            String version,
            List<String> repositories,
            BigDecimal limitUsd,
            String actor,
            String reason) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.role = role;
        this.version = version;
        this.repositories = repositories == null
                ? List.of()
                : repositories.stream()
                        .filter(repository -> repository != null && !repository.isBlank())
                        .distinct()
                        .sorted()
                        .toList();
        this.limitUsd = limitUsd;
        this.actor = actor;
        this.reason = reason == null || reason.isBlank() ? null : reason.strip();
    }

    public String role() {
        return role;
    }

    public String version() {
        return version;
    }

    /** Each once, sorted. */
    public List<String> repositories() {
        return repositories;
    }

    public BigDecimal limitUsd() {
        return limitUsd;
    }

    public String actor() {
        return actor;
    }

    public String reason() {
        return reason;
    }
}
