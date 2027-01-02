package dev.asf.controlplane;

import dev.asf.operations.core.application.checkrecovery.CheckRecoveryCommand;
import dev.asf.operations.core.application.evaluatecheck.EvaluateCheckCommand;
import dev.asf.operations.core.application.findpendingchecks.FindPendingChecksQuery;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Decides the checks whose time has come. One that fails does not keep the others from being decided. */
class DeploymentCheckSweep {

    private static final Logger LOG = LoggerFactory.getLogger(DeploymentCheckSweep.class);

    static final String LEASE = "deployment-checks";

    private final CommandBus commands;
    private final QueryBus queries;
    private final Lease lease;
    private final Duration held;

    DeploymentCheckSweep(CommandBus commands, QueryBus queries, Lease lease, Duration interval) {
        if (!interval.isPositive()) {
            throw new IllegalStateException("asf.telemetry.sweep-interval must be above zero: " + interval);
        }
        this.commands = commands;
        this.queries = queries;
        this.lease = lease;
        this.held = PullRequestPoller.heldFor(interval);
    }

    // At a fixed rate, on a thread of its own: a server that hangs does not stop the outbox relay.
    @Scheduled(fixedRateString = "${asf.telemetry.sweep-interval:1m}")
    void sweep() {
        DomainQueryResponse<List<UUID>> pending = queries.push(new FindPendingChecksQuery());
        for (var check : pending.getResponse()) {
            if (!lease.hold(LEASE, held)) {
                return;
            }
            try {
                commands.push(new EvaluateCheckCommand(check));
            } catch (RuntimeException e) {
                LOG.warn("Could not evaluate the deployment check {}: {}", check, e.toString());
            }
        }
        if (!lease.hold(LEASE, held)) {
            return;
        }
        // Whether what followed an agreed action on production is as before.
        try {
            commands.push(new CheckRecoveryCommand());
        } catch (RuntimeException e) {
            LOG.warn("Could not check the recovery of incidents: {}", e.toString());
        }
    }
}
