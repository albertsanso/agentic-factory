package dev.asf.controlplane;

import dev.asf.operations.api.ActionNotStarted;
import dev.asf.operations.api.ActionOutcomes;
import dev.asf.changedelivery.api.DiagnosisPosted;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestOpened;
import dev.asf.channels.adapter.slack.SlackApi;
import dev.asf.channels.adapter.slack.SlackChat;
import dev.asf.channels.core.ChatFailure;
import dev.asf.channels.core.NoticeKeeper;
import dev.asf.channels.core.NoticeText;
import dev.asf.changedelivery.api.ReleaseSignOffs;
import dev.asf.changedelivery.api.ReleaseSubmitted;
import dev.asf.channels.core.application.recordnotice.RecordNoticeCommand;
import dev.asf.channels.core.domain.model.BudgetSpent;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.model.WorkResult;
import dev.asf.channels.core.domain.port.Chat;
import dev.asf.channels.core.domain.port.ChatMeter;
import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.governance.api.BudgetExceeded;
import dev.asf.governance.api.GateDecisions;
import dev.asf.governance.api.GateRequested;
import dev.asf.operations.api.DeploymentRegressed;
import dev.asf.operations.api.DeploymentRegressions;
import dev.asf.platform.messaging.Subscription;
import dev.asf.platform.observability.FactoryMetrics;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemActionTaken;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemDone;
import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiFunction;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/**
 * Telling people, and taking their decisions, in chat. The handlers are registered always; without Slack nothing pushes
 * them.
 */
@Configuration
class ChannelsConfiguration {

    @Bean
    ChannelsSettings channelsSettings(
            @Value("${asf.slack.bot-token-file:}") String botTokenFile,
            @Value("${asf.slack.app-token-file:}") String appTokenFile,
            @Value("${asf.slack.api-url}") String apiUrl,
            @Value("${asf.slack.gate-reminder}") Duration reminder,
            @Value("${asf.public-url:}") String publicUrl,
            @Value("${asf.portal.dir:}") String portalDir) {
        return ChannelsSettings.read(botTokenFile, appTokenFile, apiUrl, reminder, publicUrl, portalDir);
    }

    /** Empty without Slack. */
    @Bean
    SlackConnection slackConnection(ChannelsSettings settings) {
        return new SlackConnection(
                settings.slack().map(s -> new SlackApi(s.apiUrl(), s.botToken(), s.appToken())));
    }

    @Bean
    Chat chat(SlackConnection slack) {
        return slack.api().<Chat>map(SlackChat::new).orElseGet(NoChat::new);
    }

    @Bean
    Contacts chatContacts(ApiUsers users) {
        return new ChannelContacts(users);
    }

    @Bean
    NoticeText noticeText(ChannelsSettings settings) {
        return new NoticeText(settings.publicUrl());
    }

    @Bean
    ChatMeter chatMeter(FactoryMetrics metrics) {
        return new ChatMeter() {
            @Override
            public void sent(NoticeKind kind) {
                metrics.notificationSent(kind.name().toLowerCase(Locale.ROOT));
            }

            @Override
            public void failed(NoticeKind kind) {
                metrics.notificationFailed(kind.name().toLowerCase(Locale.ROOT));
            }
        };
    }

    @Bean
    NoticeKeeper noticeKeeper(
            NoticeRepository notices,
            Chat chat,
            ChatMeter meter,
            Contacts contacts,
            @Lazy GateDecisions gates,
            @Lazy ReleaseSignOffs releases,
            @Lazy DeploymentRegressions regressions,
            @Lazy ActionOutcomes actions,
            @Lazy WorkItemApi workItems,
            @Lazy Projects projects,
            NoticeText text,
            ChannelsSettings settings,
            Clock clock) {
        return new NoticeKeeper(
                notices, chat, meter, contacts, gates, releases, regressions, actions, workItems, projects, text, settings.reminder(),
                clock);
    }

    // Each only notes that there is something to tell; NotificationSweep does the rest, so that a slow Slack holds up
    // no transition.

    @Bean
    Subscription<GateRequested> notifyOfGates(ChannelsSettings settings, CommandBus commands) {
        return notice(GateRequested.class, settings, commands, (id, event) ->
                RecordNoticeCommand.gate(id, event.workItemId(), event.gateId()));
    }

    @Bean
    Subscription<ReleaseSubmitted> notifyOfReleases(ChannelsSettings settings, CommandBus commands) {
        return notice(ReleaseSubmitted.class, settings, commands, (id, event) ->
                RecordNoticeCommand.release(id, event.project(), event.number()));
    }

    @Bean
    Subscription<DeploymentRegressed> notifyOfRegressions(ChannelsSettings settings, CommandBus commands) {
        return notice(DeploymentRegressed.class, settings, commands, (id, event) ->
                RecordNoticeCommand.regression(id, event.checkId()));
    }

    @Bean
    Subscription<ActionNotStarted> notifyOfActions(ChannelsSettings settings, CommandBus commands) {
        return notice(ActionNotStarted.class, settings, commands, (id, event) ->
                RecordNoticeCommand.action(id, event.incidentId()));
    }

    @Bean
    Subscription<WorkItemBlocked> notifyOfBlockedWork(ChannelsSettings settings, CommandBus commands) {
        return notice(WorkItemBlocked.class, settings, commands, (id, event) ->
                RecordNoticeCommand.blocked(id, event.workItemId()));
    }

    @Bean
    Subscription<BudgetExceeded> notifyOfUsedUpBudgets(ChannelsSettings settings, CommandBus commands) {
        return notice(BudgetExceeded.class, settings, commands, (id, event) -> RecordNoticeCommand.budget(
                id, event.workItemId(), new BudgetSpent(event.scope(), event.budgetUsd(), event.costUsd())));
    }

    @Bean
    Subscription<PullRequestOpened> notifyOfPullRequests(ChannelsSettings settings, CommandBus commands) {
        // An empty change has no pull request.
        return notice(PullRequestOpened.class, settings, commands, (id, event) -> event.number() == null
                ? null
                : RecordNoticeCommand.result(id, event.workItemId(), WorkResult.PULL_REQUEST_OPENED, event.url()));
    }

    /** A diagnosis without a pull request is one that the watch started. A flaky build is nobody's business. */
    @Bean
    Subscription<DiagnosisPosted> notifyOfBrokenBranches(ChannelsSettings settings, CommandBus commands) {
        return notice(DiagnosisPosted.class, settings, commands, (id, event) ->
                event.number() != null || event.flaky()
                        ? null
                        : RecordNoticeCommand.brokenBranch(
                                id, event.workItemId(), event.commit(), event.author(), event.url()));
    }

    @Bean
    Subscription<WorkItemDone> notifyOfDoneWork(ChannelsSettings settings, CommandBus commands) {
        return notice(WorkItemDone.class, settings, commands, (id, event) ->
                RecordNoticeCommand.result(id, event.workItemId(), WorkResult.DONE, null));
    }

    @Bean
    Subscription<PullRequestClosed> notifyOfClosedPullRequests(ChannelsSettings settings, CommandBus commands) {
        return notice(PullRequestClosed.class, settings, commands, (id, event) ->
                RecordNoticeCommand.result(id, event.workItemId(), WorkResult.PULL_REQUEST_CLOSED, null));
    }

    @Bean
    Subscription<WorkItemActionTaken> notifyOfCancelledWork(ChannelsSettings settings, CommandBus commands) {
        return notice(WorkItemActionTaken.class, settings, commands, (id, event) -> event.action().equals("CANCEL")
                ? RecordNoticeCommand.cancelled(id, event.workItemId(), event.actor())
                : null);
    }

    /** Without Slack nothing is kept, so that setting it up later sends no pile of old news. */
    private static <E extends dev.asf.platform.kernel.DomainEvent> Subscription<E> notice(
            Class<E> type,
            ChannelsSettings settings,
            CommandBus commands,
            BiFunction<UUID, E, RecordNoticeCommand> record) {
        return new Subscription<>(type, (id, event) -> {
            if (settings.slack().isEmpty()) {
                return;
            }
            var command = record.apply(id, event);
            if (command == null) {
                return;
            }
            var response = commands.push(command);
            if (!response.isSuccess()) {
                throw new IllegalStateException(String.valueOf(response.getResponse()));
            }
        });
    }

    record SlackConnection(java.util.Optional<SlackApi> api) {}

    /** For a factory without Slack: nothing asks it, as no notice is kept. */
    private static final class NoChat implements Chat {

        @Override
        public ChatRef post(String account, MessageContent content) {
            throw ChatFailure.temporary("No chat system is configured");
        }

        @Override
        public void update(ChatRef message, MessageContent content) {
            throw ChatFailure.temporary("No chat system is configured");
        }
    }
}
