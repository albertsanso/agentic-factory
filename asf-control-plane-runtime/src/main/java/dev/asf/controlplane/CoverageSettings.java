package dev.asf.controlplane;

import dev.asf.controlplane.DeliveryConfiguration.RepositoryFile;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.quality.core.domain.model.CoverageRule;
import dev.asf.quality.core.domain.port.CoverageRules;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;

/** The {@code coverage} of the repositories, which the execution process does not read. */
record CoverageSettings(Set<String> repositories, Map<String, CoverageRule> rules) implements CoverageRules {

    @Override
    public Optional<CoverageRule> of(String repository) {
        return Optional.ofNullable(rules.get(repository));
    }

    /** What a repository may say; {@code command} is a list, as no shell reads it. */
    static final class Declared {
        private List<String> command;
        private String report;
        private String format;

        public List<String> getCommand() {
            return command;
        }

        public void setCommand(List<String> command) {
            this.command = command;
        }

        public String getReport() {
            return report;
        }

        public void setReport(String report) {
            this.report = report;
        }

        public String getFormat() {
            return format;
        }

        public void setFormat(String format) {
            this.format = format;
        }
    }

    static CoverageSettings read(Environment environment) {
        var binder = Binder.get(environment);
        var repositories = RepositoryFile.read(environment).keySet();
        var rules = new LinkedHashMap<String, CoverageRule>();
        for (var name : repositories) {
            binder.bind("asf.sandbox.repositories." + name + ".coverage", Bindable.of(Declared.class))
                    .ifBound(declared -> rules.put(name, rule(name, declared)));
        }
        return new CoverageSettings(repositories, rules);
    }

    static CoverageRule rule(String repository, Declared declared) {
        var setting = "Repository '" + repository + "': asf.sandbox.repositories." + repository + ".coverage";
        if (declared.command == null || declared.command.isEmpty()
                || declared.command.stream().anyMatch(part -> part == null || part.isBlank())) {
            throw new IllegalStateException(setting + ".command must be a list, such as [mvn, -q, verify].");
        }
        if (declared.report == null || declared.report.isBlank() || declared.report.startsWith("/")
                || List.of(declared.report.split("/")).contains("..")) {
            throw new IllegalStateException(setting + ".report must be a path inside the repository.");
        }
        CoverageRule.Format format = null;
        for (var candidate : CoverageRule.Format.values()) {
            if (candidate.name().toLowerCase(Locale.ROOT).equals(declared.format)) {
                format = candidate;
            }
        }
        if (format == null) {
            throw new IllegalStateException(setting + ".format must be jacoco or lcov.");
        }
        return new CoverageRule(declared.command, declared.report, format);
    }

    /**
     * Work that starts now could never meet what a workflow asks about coverage in a repository that cannot be measured.
     * {@code affected} are the repositories whose work follows it.
     */
    void requireMeasurable(CompiledWorkflow current, Collection<String> affected) {
        var minimum = current.stages().stream()
                .anyMatch(stage -> stage.exit() != null && stage.exit().minCoverage() != null);
        var asking = current.stages().stream()
                .filter(stage -> stage.exit() != null
                        && (stage.exit().minCoverage() != null
                                || stage.exit().checks().contains(QualityCheck.COVERAGE_GAIN)))
                .map(CompiledWorkflow.Stage::id)
                .toList();
        if (asking.isEmpty()) {
            return;
        }
        var without = repositories.stream()
                .filter(affected::contains)
                .filter(name -> !rules.containsKey(name)).sorted().toList();
        if (!without.isEmpty()) {
            throw new IllegalStateException(
                    "The workflow %s asks for %s in stage %s, but the repositories %s say not how to "
                                    .formatted(current.ref(), minimum ? "a minimum coverage" : "a gain in coverage",
                                            asking, without)
                            + "measure it: set asf.sandbox.repositories.<name>.coverage.");
        }
    }
}
