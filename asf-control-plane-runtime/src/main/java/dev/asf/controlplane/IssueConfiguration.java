package dev.asf.controlplane;

import dev.asf.issuetracking.core.IssueCommentText;
import dev.asf.issuetracking.core.PortalAddress;
import dev.asf.issuetracking.core.application.forgetfirstlooks.ForgetFirstLooksCommand;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository.Look;
import dev.asf.issuetracking.core.domain.port.TrackerAccounts;
import dev.asf.issuetracking.github.GitHubIssueTracker;
import dev.asf.platform.github.PemKeys;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.FactoryMetrics;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * Work from issues, and what becomes of it in them. Without {@code issues} on any repository nothing asks GitHub for
 * an issue.
 */
@Configuration
class IssueConfiguration {

    @Bean
    IssueSettings issueSettings(
            Environment environment,
            @Value("${asf.public-url:}") String publicUrl,
            @Value("${asf.portal.dir:}") String portalDir) {
        return IssueSettings.read(DeliveryConfiguration.RepositoryFile.read(environment), publicUrl, portalDir);
    }

    /** The App itself is checked with the pull requests, which every repository with issues has. */
    @Bean
    IssueTracker issueTracker(
            IssueSettings settings,
            @Value("${asf.github.app-id:}") String appId,
            @Value("${asf.github.app-key-file:}") String keyFile,
            @Value("${asf.github.api-url}") String apiUrl,
            Clock clock) {
        if (settings.repositories().isEmpty() || appId.isBlank() || keyFile.isBlank()) {
            return new NoIssueTracker();
        }
        try {
            return GitHubIssueTracker.create(
                    apiUrl, appId, PemKeys.privateKey(Files.readString(Path.of(keyFile))), clock);
        } catch (IOException e) {
            throw new UncheckedIOException("The key of the GitHub App cannot be read: " + keyFile, e);
        }
    }

    /** A login says who acts in an issue, so one login is one user; without issues, two may share it. */
    @Bean
    TrackerAccounts trackerAccounts(ApiUsers users, IssueSettings settings) {
        if (!settings.repositories().isEmpty()) {
            users.requireDistinctLogins();
        }
        return users::userOfLogin;
    }

    @Bean
    IssueCommentText issueCommentText(@Value("${asf.public-url:}") String publicUrl) {
        return new IssueCommentText(new PortalAddress(publicUrl));
    }

    @Bean
    SmartInitializingSingleton forgetIssueLooks(CommandBus commands, IssueSettings settings) {
        return () -> commands.push(new ForgetFirstLooksCommand(settings.repositories().stream()
                .map(repository -> new Look(repository.name(), repository.label()))
                .collect(Collectors.toSet())));
    }

    @Bean
    IssueIntakeSweep issueIntakeSweep(
            CommandBus commands,
            IssueSettings settings,
            Lease lease,
            @Value("${asf.github.poll-interval}") Duration interval,
            FactoryMetrics metrics) {
        return new IssueIntakeSweep(commands, settings, lease, interval, metrics);
    }

    @Bean
    IssueReportSweep issueReportSweep(
            CommandBus commands,
            QueryBus queries,
            IssueSettings settings,
            Lease lease,
            @Value("${asf.issues.report-interval}") Duration interval,
            FactoryMetrics metrics) {
        return new IssueReportSweep(commands, queries, settings, lease, interval, metrics);
    }

    /** For a process without issues: nothing asks for one. */
    private static final class NoIssueTracker implements IssueTracker {

        private static IllegalStateException none() {
            return new IllegalStateException("No repository is configured for issues.");
        }

        @Override
        public List<ListedIssue> labelled(TrackedRepository repository) {
            throw none();
        }

        @Override
        public Optional<Issue> read(TrackedRepository repository, ListedIssue issue) {
            throw none();
        }

        @Override
        public Optional<Issue> readNow(TrackedRepository repository, int number) {
            throw none();
        }

        @Override
        public List<IssueComment> commentsAfter(TrackedRepository repository, int number, long after) {
            throw none();
        }

        @Override
        public long post(TrackedRepository repository, int number, String body) {
            throw none();
        }

        @Override
        public void edit(TrackedRepository repository, int number, long comment, String body) {
            throw none();
        }

        @Override
        public Optional<Long> findOwn(TrackedRepository repository, int number, String marker) {
            throw none();
        }
    }
}
