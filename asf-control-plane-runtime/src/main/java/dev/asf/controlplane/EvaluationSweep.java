package dev.asf.controlplane;

import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.TrialEnded;
import dev.asf.platform.messaging.Subscription;
import dev.asf.quality.core.TrialClaim;
import dev.asf.quality.core.application.claimtrialgrading.ClaimTrialGradingCommand;
import dev.asf.quality.core.application.endevaluations.EndEvaluationsCommand;
import dev.asf.quality.core.application.gradetrial.GradeTrialCommand;
import dev.asf.quality.core.application.recordtrialend.RecordTrialEndCommand;
import dev.asf.quality.core.application.renewtrialgrading.RenewTrialGradingCommand;
import dev.asf.quality.core.application.starttrials.StartTrialsCommand;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Moves evaluations on, outside any workflow, as a trial waits minutes for its run: each tick claims trials whose run
 * ended and grades them on threads of its own, requests waiting trials, at most {@code parallelism} running at a time
 * so that real work keeps most workers, and ends evaluations that have nothing left to do.
 */
@Configuration(proxyBeanMethods = false)
class EvaluationSweep {

    /** Stored only marks the trial, so a repeated event changes nothing. */
    @Bean
    Subscription<TrialEnded> recordTrialResult(CommandBus commands) {
        return new Subscription<>(TrialEnded.class, (_, event) -> {
            var response = commands.push(new RecordTrialEndCommand(
                    event.runId().value(),
                    event.outcome().equals("FAILED"),
                    event.cause() == FailureCause.AGENT,
                    event.durationMillis()));
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    @Bean
    Sweep evaluations(
            CommandBus commands,
            @Value("${asf.evaluation.sweep-interval}") Duration interval,
            @Value("${asf.evaluation.parallelism}") int parallelism) {
        if (!interval.isPositive()) {
            throw new IllegalArgumentException("asf.evaluation.sweep-interval must be above zero: " + interval);
        }
        if (parallelism < 1) {
            throw new IllegalArgumentException("asf.evaluation.parallelism must be at least 1: " + parallelism);
        }
        return new Sweep(commands, parallelism);
    }

    static class Sweep {

        private final CommandBus commands;
        private final int parallelism;
        private final ExecutorService executor;
        /** The trials that are graded here, by their run. */
        private final Map<UUID, UUID> grading = new ConcurrentHashMap<>();

        Sweep(CommandBus commands, int parallelism) {
            this.commands = commands;
            this.parallelism = parallelism;
            this.executor = Executors.newFixedThreadPool(
                    parallelism, Thread.ofPlatform().name("grading-", 1).factory());
        }

        @Scheduled(fixedRateString = "${asf.evaluation.sweep-interval}")
        void sweep() {
            grading.forEach((run, evaluation) -> commands.push(new RenewTrialGradingCommand(evaluation, run)));
            while (grading.size() < parallelism
                    && commands.push(new ClaimTrialGradingCommand()).getResponse() instanceof TrialClaim claim) {
                grading.put(claim.run(), claim.evaluationId());
                executor.execute(() -> grade(claim));
            }
            commands.push(new StartTrialsCommand(parallelism));
            commands.push(new EndEvaluationsCommand());
        }

        private void grade(TrialClaim claim) {
            try {
                commands.push(new GradeTrialCommand(claim.evaluationId(), claim.run()));
            } catch (RuntimeException e) {
                // The lease expires and the trial is claimed again.
                LoggerFactory.getLogger(EvaluationSweep.class)
                        .warn("The grade of the trial {} could not be recorded", claim.run(), e);
            } finally {
                grading.remove(claim.run());
            }
        }

        @PreDestroy
        void stop() {
            executor.shutdownNow();
        }
    }
}
