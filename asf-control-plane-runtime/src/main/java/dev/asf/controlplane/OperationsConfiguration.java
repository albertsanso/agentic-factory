package dev.asf.controlplane;

import dev.asf.changedelivery.api.ProductionDeployed;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.operations.adapter.api.DeploymentRegressionsAdapter;
import dev.asf.operations.api.DeploymentRegressions;
import dev.asf.operations.core.domain.port.Telemetry;
import dev.asf.operations.core.domain.port.TelemetryTargets;
import dev.asf.operations.core.application.opencheck.OpenCheckCommand;
import dev.asf.operations.prometheus.PrometheusTelemetry;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.messaging.Subscription;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;

/** Checks of deployments against the telemetry. */
@Configuration
class OperationsConfiguration {

    @Bean
    TelemetryTargets telemetryTargets(Environment environment, DeliveryTargets delivery) {
        return TelemetryFile.targets(DeliveryConfiguration.RepositoryFile.read(environment), delivery);
    }

    @Bean
    DeploymentRegressions deploymentRegressions(@Lazy QueryBus queries) {
        return new DeploymentRegressionsAdapter(queries);
    }

    /** The server is needed only if a repository names signals. */
    @Bean
    Telemetry telemetry(
            TelemetryTargets targets,
            @Value("${asf.telemetry.url:}") String url,
            @Value("${asf.telemetry.token-file:}") String tokenFile) {
        var checked = targets.repositories().stream().filter(name -> targets.find(name).isPresent()).findFirst();
        if (url.isBlank()) {
            checked.ifPresent(repository -> {
                throw new IllegalStateException("Repository '" + repository
                        + "' has telemetry, but the server is not set: ASF_TELEMETRY_URL is missing.");
            });
            return (query, from, to) -> java.util.List.of();
        }
        var scheme = URI.create(url).getScheme();
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalStateException("ASF_TELEMETRY_URL must start with http:// or https://");
        }
        return new PrometheusTelemetry(url, token(tokenFile));
    }

    private static String token(String file) {
        if (file.isBlank()) {
            return null;
        }
        try {
            return Files.readString(Path.of(file)).strip();
        } catch (IOException e) {
            throw new IllegalStateException("ASF_TELEMETRY_TOKEN_FILE cannot be read: " + file, e);
        }
    }

    @Bean
    Subscription<ProductionDeployed> onProductionDeployedForCheck(CommandBus commands) {
        return new Subscription<>(ProductionDeployed.class, (_, event) -> commands.push(new OpenCheckCommand(
                event.deploymentId(), event.repository(), event.commit(), event.deployedAt())));
    }

    @Bean
    DeploymentCheckSweep deploymentCheckSweep(
            CommandBus commands,
            QueryBus queries,
            Lease lease,
            @Value("${asf.telemetry.sweep-interval:1m}") Duration interval) {
        return new DeploymentCheckSweep(commands, queries, lease, interval);
    }
}
