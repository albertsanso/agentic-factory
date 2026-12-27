package dev.asf.controlplane;

import dev.asf.controlplane.DeliveryConfiguration.RepositoryFile;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.quality.core.domain.model.EndToEndRule;
import dev.asf.quality.core.domain.port.EndToEndRules;
import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/** The {@code preview} and {@code end-to-end} of the repositories, which the execution process does not read. */
record PreviewSettings(
        Set<String> repositories, Map<String, Application> applications, Map<String, EndToEndRule> tests)
        implements EndToEndRules {

    static final Duration DEFAULT_START_TIMEOUT = Duration.ofMinutes(2);
    static final Duration MAX_START_TIMEOUT = Duration.ofMinutes(5);

    /** How an application is built, if it needs to be, and started. */
    record Application(List<String> build, List<String> start, int port, String ready, Duration startTimeout) {}

    Optional<Application> application(String repository) {
        return Optional.ofNullable(applications.get(repository));
    }

    @Override
    public Optional<EndToEndRule> of(String repository) {
        return Optional.ofNullable(tests.get(repository));
    }

    /**
     * Work that starts now could never meet a workflow that asks for end-to-end tests in a repository that does not say
     * how to run them. {@code affected} are the repositories whose work follows it.
     */
    void requireTested(CompiledWorkflow current, Collection<String> affected) {
        var asking = current.stages().stream()
                .filter(stage -> stage.exit() != null && stage.exit().checks().contains(QualityCheck.END_TO_END))
                .map(CompiledWorkflow.Stage::id)
                .toList();
        if (asking.isEmpty()) {
            return;
        }
        var without = repositories.stream()
                .filter(affected::contains)
                .filter(name -> !tests.containsKey(name))
                .sorted()
                .toList();
        if (!without.isEmpty()) {
            throw new IllegalStateException(
                    "The workflow %s asks for end-to-end tests in stage %s, but the repositories %s say not how to run "
                                    .formatted(current.ref(), asking, without)
                            + "them: set asf.sandbox.repositories.<name>.preview and .end-to-end.");
        }
    }

    /** What a repository may say; commands are lists, as no shell reads them. */
    static final class Declared {
        private List<String> build;
        private List<String> start;
        private Integer port;
        private String ready;
        private Duration startTimeout;

        public List<String> getBuild() {
            return build;
        }

        public void setBuild(List<String> build) {
            this.build = build;
        }

        public List<String> getStart() {
            return start;
        }

        public void setStart(List<String> start) {
            this.start = start;
        }

        public Integer getPort() {
            return port;
        }

        public void setPort(Integer port) {
            this.port = port;
        }

        public String getReady() {
            return ready;
        }

        public void setReady(String ready) {
            this.ready = ready;
        }

        public Duration getStartTimeout() {
            return startTimeout;
        }

        public void setStartTimeout(Duration startTimeout) {
            this.startTimeout = startTimeout;
        }
    }

    static final class DeclaredTests {
        private List<String> command;

        public List<String> getCommand() {
            return command;
        }

        public void setCommand(List<String> command) {
            this.command = command;
        }
    }

    static PreviewSettings read(Environment environment) {
        var binder = Binder.get(environment);
        var repositories = RepositoryFile.read(environment).keySet();
        var applications = new LinkedHashMap<String, Application>();
        var tests = new LinkedHashMap<String, EndToEndRule>();
        for (var name : repositories) {
            var prefix = "asf.sandbox.repositories." + name + ".";
            bind(binder, name, prefix + "preview", Declared.class)
                    .ifPresent(declared -> applications.put(name, application(name, declared)));
            bind(binder, name, prefix + "end-to-end", DeclaredTests.class).ifPresent(declared -> {
                var setting = "Repository '" + name + "': " + prefix + "end-to-end";
                var application = applications.get(name);
                if (application == null) {
                    throw new IllegalStateException(setting + " needs " + prefix + "preview, which starts the application.");
                }
                requireCommand(declared.command, setting + ".command");
                tests.put(name, new EndToEndRule(
                        application.build(), application.start(), application.port(), application.ready(),
                        application.startTimeout(), declared.command));
            });
        }
        return new PreviewSettings(repositories, applications, tests);
    }

    private static <T> Optional<T> bind(Binder binder, String repository, String setting, Class<T> type) {
        try {
            return Optional.ofNullable(binder.bind(setting, Bindable.of(type)).orElse(null));
        } catch (BindException e) {
            throw new IllegalStateException(
                    "Repository '%s': %s has a setting of the wrong kind: %s".formatted(repository, setting, e.getName()),
                    e);
        }
    }

    private static Application application(String repository, Declared declared) {
        var setting = "Repository '" + repository + "': asf.sandbox.repositories." + repository + ".preview";
        if (declared.build != null) {
            requireCommand(declared.build, setting + ".build");
        }
        requireCommand(declared.start, setting + ".start");
        if (declared.port == null || declared.port < 1 || declared.port > 65535) {
            throw new IllegalStateException(setting + ".port must be a port, from 1 to 65535.");
        }
        if (declared.ready == null || !declared.ready.startsWith("/")
                || declared.ready.chars().anyMatch(c -> c <= ' ' || c >= 0x7f)) {
            throw new IllegalStateException(setting + ".ready must be a path, such as /health.");
        }
        var timeout = declared.startTimeout == null ? DEFAULT_START_TIMEOUT : declared.startTimeout;
        if (!timeout.isPositive() || timeout.compareTo(MAX_START_TIMEOUT) > 0) {
            throw new IllegalStateException(setting + ".start-timeout must be at most 5m.");
        }
        return new Application(
                declared.build == null ? List.of() : List.copyOf(declared.build),
                List.copyOf(declared.start), declared.port, declared.ready, timeout);
    }

    private static void requireCommand(List<String> command, String setting) {
        if (command == null || command.isEmpty() || command.stream().anyMatch(part -> part == null || part.isBlank())) {
            throw new IllegalStateException(setting + " must be a list, such as [npm, start].");
        }
    }
}
