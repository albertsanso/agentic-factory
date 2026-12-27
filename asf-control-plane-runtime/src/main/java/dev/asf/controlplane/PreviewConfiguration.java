package dev.asf.controlplane;

import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.PullRequestClosed;
import dev.asf.changedelivery.api.PullRequestMerged;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Subscription;
import dev.asf.platform.portal.PortalSessions;
import dev.asf.preview.core.domain.port.VisitorSessions;
import dev.asf.preview.core.Launcher;
import dev.asf.preview.core.PreviewAdvance;
import dev.asf.preview.core.VersionChoice;
import dev.asf.preview.core.application.stoppreview.StopPreviewCommand;
import dev.asf.preview.core.domain.model.PreviewRule;
import dev.asf.preview.core.domain.port.PreviewRepository;
import dev.asf.preview.core.domain.port.PreviewRules;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import java.time.Clock;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** Previews of changes. */
@Configuration
class PreviewConfiguration {

    @Bean
    PreviewRules previewRules(PreviewSettings settings) {
        return repository -> settings.application(repository)
                .map(a -> new PreviewRule(a.build(), a.start(), a.port(), a.ready(), a.startTimeout()));
    }

    @Bean
    PreviewAddressSettings previewAddresses(
            @Value("${asf.preview.url:}") String url,
            @Value("${asf.preview.port}") int port,
            @Value("${asf.public-url:}") String publicUrl) {
        var settings = PreviewAddressSettings.read(url, port, publicUrl);
        settings.warning().ifPresent(warning -> LoggerFactory.getLogger(PreviewConfiguration.class).warn(warning));
        return settings;
    }

    @Bean
    VisitorSessions visitorSessions(@Lazy PortalSessions sessions) {
        return sessions::userOf;
    }

    @Bean
    VersionChoice versionChoice(
            @Lazy RunApi runs,
            @Lazy GateRecords gates,
            @Lazy ChangeDeliveryApi delivery,
            @Lazy Workflows workflows) {
        return new VersionChoice(runs, gates, delivery, workflows);
    }

    @Bean
    PreviewAdvance previewAdvance(
            PreviewRepository previews,
            @Lazy WorkItemApi workItems,
            VersionChoice versions,
            PreviewRules rules,
            SandboxApi sandboxes,
            Clock clock) {
        return new PreviewAdvance(
                previews, workItems, versions, rules, new Launcher(sandboxes, previews, clock), sandboxes, clock);
    }

    // These only mark the preview; the sweep removes its sandbox. It looks at the work item as well, so an event that
    // arrives before the preview exists loses nothing.

    @Bean
    Subscription<PullRequestMerged> endPreviewOfAMergedPullRequest(CommandBus commands) {
        return new Subscription<>(PullRequestMerged.class, (_, event) -> end(commands, event.workItemId()));
    }

    @Bean
    Subscription<PullRequestClosed> endPreviewOfAClosedPullRequest(CommandBus commands) {
        return new Subscription<>(PullRequestClosed.class, (_, event) -> end(commands, event.workItemId()));
    }

    @Bean
    Subscription<WorkItemCancelled> endPreviewOfCancelledWork(CommandBus commands) {
        return new Subscription<>(WorkItemCancelled.class, (_, event) -> end(commands, event.workItemId()));
    }

    @Bean
    Subscription<WorkItemDone> endPreviewOfDoneWork(CommandBus commands) {
        return new Subscription<>(WorkItemDone.class, (_, event) -> end(commands, event.workItemId()));
    }

    private static void end(CommandBus commands, WorkItemId workItemId) {
        commands.push(new StopPreviewCommand(workItemId, null, "The work ended"));
    }
}
