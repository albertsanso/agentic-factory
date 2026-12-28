package dev.asf.controlplane;

import dev.asf.channels.adapter.slack.SlackInteractions;
import dev.asf.channels.adapter.slack.SocketMode;
import dev.asf.platform.observability.FactoryMetrics;
import jakarta.annotation.PreDestroy;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Connects to Slack once the process has started, to hear what people do there. */
@Component
class SlackListener {

    private final SocketMode socket;

    SlackListener(
            ChannelsConfiguration.SlackConnection slack,
            CommandBus commands,
            QueryBus queries,
            NotificationSweep sweep,
            FactoryMetrics metrics) {
        this.socket = slack.api()
                .map(api -> new SocketMode(api, new SlackInteractions(api, commands, queries, sweep::wake)))
                .orElse(null);
        if (socket != null) {
            metrics.chatConnection(socket::connected);
        }
    }

    @EventListener(ApplicationReadyEvent.class)
    void connect() {
        if (socket != null) {
            socket.start();
        }
    }

    @PreDestroy
    void stop() {
        if (socket != null) {
            socket.close();
        }
    }
}
