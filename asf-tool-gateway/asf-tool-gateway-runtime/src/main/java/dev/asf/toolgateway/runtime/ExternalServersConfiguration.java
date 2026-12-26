package dev.asf.toolgateway.runtime;

import dev.asf.agentexecution.api.ExternalToolRegistry;
import dev.asf.agentexecution.client.HttpExternalToolRegistry;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import dev.asf.toolgateway.adapter.mcp.McpExternalServers;
import dev.asf.toolgateway.api.ToolServer;
import dev.asf.toolgateway.api.ToolServers;
import dev.asf.toolgateway.core.ExternalToolWatch;
import dev.asf.toolgateway.core.application.observeserver.ObserveServerCommand;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * The external servers of {@code config/tool-servers.yaml} and their credentials, which only this process reads. With
 * a mistake in them it does not start. External servers never count for readiness.
 */
@Configuration(proxyBeanMethods = false)
class ExternalServersConfiguration {

    private static final Duration LONGEST_INTERVAL = Duration.ofSeconds(60);

    /** The paths are taken as text, as Spring would read a relative one as a resource of the web application. */
    @Bean
    ExternalServerSettings externalServerSettings(
            @Value("${asf.tool-servers-file}") String file,
            @Value("${asf.tool-credentials-dir}") String credentials) {
        var servers = read(Path.of(file));
        var settings = servers.byName().values().stream()
                .map(server -> new McpExternalServers.Server(
                        server.name(), server.url(), credential(server, Path.of(credentials)), server.timeout()))
                .toList();
        SecretLogFilter.install(settings.stream()
                .filter(server -> server.credential() != null)
                .map(server -> server.credential().secret())
                .toList());
        return new ExternalServerSettings(servers, settings);
    }

    record ExternalServerSettings(ToolServers servers, List<McpExternalServers.Server> connections) {}

    private static ToolServers read(Path file) {
        if (!Files.exists(file)) {
            return ToolServers.NONE;
        }
        try {
            return ToolServers.parse(new Yaml(new SafeConstructor(new LoaderOptions())).load(Files.readString(file)));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            throw new IllegalStateException(file + ": " + e.getMessage(), e);
        }
    }

    private static McpExternalServers.Credential credential(ToolServer server, Path directory) {
        if (server.credential() == null) {
            return null;
        }
        var file = directory.resolve(server.name());
        String secret;
        try {
            secret = Files.readString(file).strip();
        } catch (IOException e) {
            throw new IllegalStateException("Server '%s': its credential cannot be read from %s"
                    .formatted(server.name(), file));
        }
        if (secret.isEmpty() || secret.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalStateException("Server '%s': %s must hold one line with the credential"
                    .formatted(server.name(), file));
        }
        return server.credential().equals("bearer")
                ? new McpExternalServers.Credential("Authorization", "Bearer " + secret, secret)
                : new McpExternalServers.Credential(
                        server.credential().substring("header:".length()), secret, secret);
    }

    @Bean
    McpExternalServers externalServers(ExternalServerSettings settings) {
        return new McpExternalServers(settings.connections());
    }

    @Bean
    ExternalToolRegistry externalToolRegistry(
            @Value("${asf.control-plane-url}") URI url, TokenIssuer identity, ObservationRegistry observations) {
        return new HttpExternalToolRegistry(ToolGatewayApplication.http(
                url, Duration.ofSeconds(10), identity, ServiceName.CONTROL_PLANE, observations));
    }

    @Bean
    ExternalToolWatch externalToolWatch(
            ExternalServerSettings settings,
            McpExternalServers servers,
            ExternalToolRegistry registry,
            @Value("${asf.tool-observation-interval}") Duration interval) {
        var configured = settings.servers().byName().values().stream()
                .collect(Collectors.toMap(ToolServer::name, server -> Set.copyOf(server.tools())));
        return new ExternalToolWatch(configured, servers, registry, interval(interval), Clock.systemUTC());
    }

    @Bean
    Observer toolObserver(
            CommandBus commands,
            ExternalServerSettings settings,
            @Value("${asf.tool-observation-interval}") Duration interval) {
        return new Observer(commands, settings.servers().byName().keySet(), interval(interval));
    }

    @Bean
    ApplicationRunner observeToolServers(Observer observer) {
        return _ -> observer.start();
    }

    /** A change is noticed at most a minute after the server shows it, so the interval can only be shortened. */
    private static Duration interval(Duration interval) {
        return interval.compareTo(LONGEST_INTERVAL) < 0 ? interval : LONGEST_INTERVAL;
    }

    /** Looks at each server on a timer of its own, so that one that hangs does not hold up the others. */
    static final class Observer implements DisposableBean {

        private final CommandBus commands;
        private final Set<String> servers;
        private final Duration interval;
        private final List<ScheduledExecutorService> timers = new ArrayList<>();

        Observer(CommandBus commands, Set<String> servers, Duration interval) {
            this.commands = commands;
            this.servers = servers;
            this.interval = interval;
        }

        void start() {
            for (var server : servers) {
                var timer = Executors.newSingleThreadScheduledExecutor(
                        Thread.ofVirtual().name("tool-server-" + server).factory());
                timers.add(timer);
                timer.scheduleWithFixedDelay(() -> observe(server), 0, interval.toMillis(), TimeUnit.MILLISECONDS);
            }
        }

        /** Whatever goes wrong, the timer goes on. */
        private void observe(String server) {
            try {
                commands.push(new ObserveServerCommand(server));
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(Observer.class)
                        .warn("Could not look at the server {}: {}", server, e.getClass().getName());
            }
        }

        int timers() {
            return timers.size();
        }

        @Override
        public void destroy() {
            timers.forEach(ScheduledExecutorService::shutdownNow);
        }
    }
}
