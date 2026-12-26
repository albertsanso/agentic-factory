package dev.asf.execution.runtime;

import org.springframework.util.unit.DataSize;
import org.springframework.beans.factory.annotation.Value;
import dev.asf.platform.web.ChangeSizeLimit;
import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Isolation;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.docker.GitSourceControl;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.application.createsandbox.CreateSandboxCommandHandler;
import dev.asf.execution.core.application.destroysandbox.DestroySandboxCommandHandler;
import dev.asf.execution.core.application.drainegress.DrainEgressCommandHandler;
import dev.asf.execution.core.application.findconflicts.FindConflictsQueryHandler;
import dev.asf.execution.core.application.findrepositories.FindRepositoriesQueryHandler;
import dev.asf.execution.core.application.findsandboxchanges.FindSandboxChangesQueryHandler;
import dev.asf.execution.core.application.readsandboxfile.ReadSandboxFileQueryHandler;
import dev.asf.execution.core.application.runprogram.RunProgramCommandHandler;
import dev.asf.execution.core.domain.model.Repository;
import dev.asf.execution.core.domain.model.Scanner;
import dev.asf.platform.observability.Spans;
import java.util.HashMap;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.SynchronousCommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.albertsanso.commons.query.SynchronousQueryBus;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;

@SpringBootApplication(scanBasePackages = "dev.asf.execution")
@EnableConfigurationProperties(SandboxProperties.class)
public class ExecutionApplication {

    public static void main(String[] args) {
        // Before anything else, so that nothing is served if commands would be changed.
        LocaleCheck.requireUtf8(System.getProperty("sun.jnu.encoding"));
        SpringApplication.run(ExecutionApplication.class, args);
    }

    @Bean
    CommandBus commandBus(SandboxService sandboxes) {
        return new SynchronousCommandBus(List.of(
                new CreateSandboxCommandHandler(sandboxes),
                new RunProgramCommandHandler(sandboxes),
                new DrainEgressCommandHandler(sandboxes),
                new DestroySandboxCommandHandler(sandboxes)));
    }

    @Bean
    QueryBus queryBus(SandboxService sandboxes) {
        return new SynchronousQueryBus(List.of(
                new FindSandboxChangesQueryHandler(sandboxes),
                new FindConflictsQueryHandler(sandboxes),
                new ReadSandboxFileQueryHandler(sandboxes),
                new FindRepositoriesQueryHandler(sandboxes)));
    }

    @Bean
    SandboxService sandboxService(
            SandboxProperties properties,
            DockerRuntime containers,
            Spans spans,
            @Value("${asf.max-change-size}") DataSize maxChangeSize) {
        var repositories = new HashMap<String, Repository>();
        properties.repositories().forEach((name, repository) -> repositories.put(
                name,
                new Repository(
                        repository.url(),
                        repository.image() == null ? properties.defaultImage() : repository.image(),
                        repository.egress())));
        return new SandboxService(
                repositories,
                new GitSourceControl(),
                new TracedContainerRuntime(containers, spans),
                ChangeSizeLimit.bytes(maxChangeSize),
                new Scanner(properties.scannerImage(), properties.scannerEgress()));
    }

    @Bean
    DockerRuntime containers(SandboxProperties properties) {
        return new DockerRuntime(
                properties.containerCli(),
                new Limits(
                        properties.memory(),
                        properties.cpus(),
                        properties.processes(),
                        properties.workspaceSize(),
                        properties.lifetime()),
                properties.egressProxyImage(),
                isolation(properties));
    }

    private static Isolation isolation(SandboxProperties properties) {
        if (properties.isolation() == SandboxProperties.Isolation.OWN_KERNEL) {
            return Isolation.ownKernel(properties.runtime());
        }
        LoggerFactory.getLogger(ExecutionApplication.class)
                .warn("Sandboxes share the kernel of the host (asf.sandbox.isolation is shared-kernel). A flaw of that "
                        + "kernel lets generated code reach this machine. Use this for development only.");
        return Isolation.sharedKernel();
    }

    @Bean
    HealthIndicator containerToolHealthIndicator(DockerRuntime containers) {
        return () -> containers.answers() ? Health.up().build() : Health.down().build();
    }
}
