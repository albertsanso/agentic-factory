package dev.asf.execution.runtime;

import org.springframework.util.unit.DataSize;
import org.springframework.beans.factory.annotation.Value;
import dev.asf.platform.web.ChangeSizeLimit;
import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.kubernetes.ClusterSettings;
import dev.asf.execution.adapter.kubernetes.KubernetesRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Isolation;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.process.GitSourceControl;
import dev.asf.execution.core.ApplicationService;
import dev.asf.execution.core.Previews;
import dev.asf.execution.core.SandboxService;
import dev.asf.execution.core.application.requestapplication.RequestApplicationCommandHandler;
import dev.asf.execution.core.application.startapplication.StartApplicationCommandHandler;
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
import dev.asf.execution.core.domain.port.ContainerRuntime;
import dev.asf.platform.observability.Spans;
import java.nio.file.Path;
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
    CommandBus commandBus(SandboxService sandboxes, ApplicationService applications) {
        return new SynchronousCommandBus(List.of(
                new CreateSandboxCommandHandler(sandboxes),
                new RunProgramCommandHandler(sandboxes),
                new DrainEgressCommandHandler(sandboxes),
                new DestroySandboxCommandHandler(sandboxes),
                new StartApplicationCommandHandler(applications),
                new RequestApplicationCommandHandler(applications)));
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
            ContainerRuntime containers,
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
                new Scanner(properties.scannerImage(), properties.scannerEgress()),
                new Previews(properties.egressProxyImage(), properties.maxPreviewLifetime()));
    }

    @Bean
    ApplicationService applicationService(ContainerRuntime containers) {
        return new ApplicationService(containers);
    }

    @Bean
    ContainerRuntime containers(SandboxProperties properties) {
        return properties.platform() == SandboxProperties.Platform.KUBERNETES
                ? cluster(properties)
                : containerTool(properties);
    }

    private static ContainerRuntime cluster(SandboxProperties properties) {
        var cluster = properties.kubernetes();
        LoggerFactory.getLogger(ExecutionApplication.class)
                .info("Sandboxes run on the cluster, in namespace {}. asf.sandbox.processes has no effect there; the "
                        + "kubelet of each node limits processes (podPidsLimit).", cluster.namespace());
        return new KubernetesRuntime(new ClusterSettings(
                cluster.kubectl(),
                Path.of(cluster.kubeconfig()),
                cluster.namespace(),
                cluster.runtimeClass(),
                cluster.runtimeClassEgress(),
                cluster.cpuRequest(),
                cluster.startTimeout(),
                properties.memory(),
                properties.cpus(),
                properties.workspaceSize(),
                properties.lifetime(),
                properties.egressProxyImage()));
    }

    private static ContainerRuntime containerTool(SandboxProperties properties) {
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
    HealthIndicator containerToolHealthIndicator(ContainerRuntime containers) {
        return () -> containers.answers() ? Health.up().build() : Health.down().build();
    }
}
