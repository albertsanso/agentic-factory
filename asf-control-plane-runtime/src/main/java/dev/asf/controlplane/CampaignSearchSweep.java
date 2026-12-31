package dev.asf.controlplane;

import dev.asf.quality.api.RepositorySearch;
import dev.asf.quality.api.SearchCriterion;
import dev.asf.quality.api.SearchResult;
import dev.asf.workmanagement.core.SearchAnswer;
import dev.asf.workmanagement.core.SearchTask;
import dev.asf.workmanagement.core.application.claimcampaignsearch.ClaimCampaignSearchCommand;
import dev.asf.workmanagement.core.application.storecampaignsearch.StoreCampaignSearchCommand;
import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Makes the searches of campaigns that wait, on threads of its own and outside any transaction: one takes minutes. A
 * claim that is lost here, because the process ends, is taken again when its lease ran out.
 */
@Component
class CampaignSearchSweep {

    private final CommandBus commands;
    private final RepositorySearch search;
    private final int parallelism;
    private final ExecutorService executor;
    private final AtomicInteger running = new AtomicInteger();

    CampaignSearchSweep(CommandBus commands, @Lazy RepositorySearch search, CampaignSettings settings) {
        this.commands = commands;
        this.search = search;
        this.parallelism = settings.searchParallelism();
        this.executor = Executors.newFixedThreadPool(
                parallelism, Thread.ofPlatform().name("campaign-search-", 1).factory());
    }

    @Scheduled(fixedDelayString = "${asf.campaigns.search-interval}")
    void sweep() {
        while (running.get() < parallelism) {
            var response = commands.push(new ClaimCampaignSearchCommand());
            if (!(response.getResponse() instanceof List<?> claimed) || claimed.isEmpty()) {
                return;
            }
            var task = (SearchTask) claimed.getFirst();
            running.incrementAndGet();
            executor.execute(() -> make(task));
        }
    }

    private void make(SearchTask task) {
        try {
            var result = search.search(task.searchId(), task.attempt(), task.repository(), criterion(task));
            commands.push(new StoreCampaignSearchCommand(
                    task.campaign(), task.repository(), task.criterionRevision(), task.attempt(), answer(result)));
        } catch (RuntimeException e) {
            // The lease expires and the search is claimed again.
            LoggerFactory.getLogger(CampaignSearchSweep.class)
                    .warn("The search of {} for campaign {} failed", task.repository(), task.campaign(), e);
        } finally {
            running.decrementAndGet();
        }
    }

    private static SearchCriterion criterion(SearchTask task) {
        return switch (task.criterion()) {
            case dev.asf.workmanagement.core.domain.model.SearchCriterion.Advisory a ->
                new SearchCriterion.Advisory(a.id());
            case dev.asf.workmanagement.core.domain.model.SearchCriterion.Dependency d ->
                new SearchCriterion.Dependency(d.ecosystem(), d.name(), d.version());
            case dev.asf.workmanagement.core.domain.model.SearchCriterion.Text t ->
                new SearchCriterion.Text(t.text(), t.paths());
        };
    }

    private static SearchAnswer answer(SearchResult result) {
        return new SearchAnswer(
                SearchState.valueOf(result.outcome().name()),
                result.reason(),
                result.matches().stream()
                        .map(match -> new SearchMatch(match.path(), match.name(), match.version()))
                        .toList(),
                result.more(),
                result.vulnerabilityData(),
                result.retryable());
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
