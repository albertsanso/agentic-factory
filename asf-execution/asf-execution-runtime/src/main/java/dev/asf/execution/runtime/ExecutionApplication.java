package dev.asf.execution.runtime;

import dev.asf.execution.adapter.docker.DockerRuntime;
import dev.asf.execution.adapter.docker.DockerRuntime.Limits;
import dev.asf.execution.adapter.docker.GitSourceControl;
import dev.asf.execution.core.Repository;
import dev.asf.execution.core.SandboxService;
import java.util.HashMap;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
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
    SandboxService sandboxService(SandboxProperties properties) {
        var repositories = new HashMap<String, Repository>();
        properties.repositories().forEach((name, repository) -> repositories.put(
                name,
                new Repository(
                        repository.url(),
                        repository.image() == null ? properties.defaultImage() : repository.image())));
        return new SandboxService(
                repositories,
                new GitSourceControl(),
                new DockerRuntime(
                        properties.containerCli(),
                        new Limits(
                                properties.memory(),
                                properties.cpus(),
                                properties.processes(),
                                properties.workspaceSize(),
                                properties.lifetime())));
    }
}
