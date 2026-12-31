package dev.asf.controlplane;

import dev.asf.agentexecution.api.StageResults;
import dev.asf.knowledge.api.ArtifactStore;
import dev.asf.quality.adapter.api.RepositorySearchAdapter;
import dev.asf.quality.adapter.api.VerificationAdapter;
import dev.asf.quality.core.RepositoryFind;
import dev.asf.quality.core.domain.port.FactoryCheck;
import dev.asf.quality.core.TestsCheck;
import dev.asf.quality.core.TestOnlyCheck;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.quality.core.Verifier;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.port.AcceptedFindingRepository;
import dev.asf.quality.core.domain.port.VerificationRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.nio.file.Path;
import java.time.Clock;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.core.env.Environment;
import org.springframework.boot.ApplicationRunner;
import dev.asf.quality.core.domain.port.CoverageBaselines;
import dev.asf.quality.core.domain.port.SandboxRemovals;
import dev.asf.quality.core.CoverageCheck;
import dev.asf.quality.core.EndToEndCheck;
import dev.asf.quality.core.SandboxCleanup;
import dev.asf.quality.core.ScanCheck;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.projectworkflow.core.domain.port.ProjectRepository;
import dev.asf.execution.api.SandboxApi;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;

/** The checks of the exit criteria of stages. */
@Configuration
class QualityConfiguration {

    @Bean
    QualityRules qualityRules(@Value("${asf.quality-file}") String file) {
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        return QualityFile.read(Path.of(file));
    }

    @Bean
    FactoryCheck testsCheck(QualityRules rules, @Lazy StageResults results) {
        return new TestsCheck(rules, results);
    }

    @Bean
    FactoryCheck testOnlyCheck(QualityRules rules, @Lazy StageResults results) {
        return new TestOnlyCheck(rules, results);
    }

    @Bean
    SandboxCleanup sandboxCleanup(SandboxApi sandboxes, SandboxRemovals removals) {
        return new SandboxCleanup(sandboxes, removals);
    }

    @Bean
    FactoryCheck scanCheck(SandboxApi sandboxes, SandboxCleanup cleanup, QualityRules rules, Clock clock) {
        return new ScanCheck(sandboxes, cleanup, rules, clock);
    }

    @Bean
    RepositoryFind repositoryFind(SandboxApi sandboxes, SandboxCleanup cleanup) {
        return new RepositoryFind(sandboxes, cleanup);
    }

    @Bean
    RepositorySearchAdapter repositorySearchAdapter(QueryBus queries) {
        return new RepositorySearchAdapter(queries);
    }

    @Bean
    CoverageSettings coverageSettings(Environment environment) {
        return CoverageSettings.read(environment);
    }

    @Bean
    FactoryCheck coverageCheck(
            CoverageSettings coverage,
            QualityRules rules,
            SandboxApi sandboxes,
            CoverageBaselines baselines,
            SandboxCleanup cleanup) {
        return new CoverageCheck(coverage, rules, sandboxes, baselines, cleanup);
    }

    @Bean
    PreviewSettings previewSettings(Environment environment) {
        return PreviewSettings.read(environment);
    }

    @Bean
    FactoryCheck endToEndCheck(PreviewSettings preview, SandboxApi sandboxes, SandboxCleanup cleanup) {
        return new EndToEndCheck(preview, sandboxes, cleanup);
    }

    /** After the definitions are published, and before the web server takes intents. */
    @Bean
    ApplicationRunner requireMeasurableCoverage(
            ProjectRepository projects,
            Workflows workflows,
            CoverageSettings coverage,
            PreviewSettings preview) {
        return _ -> ProjectConfiguration.requireMeasurable(projects, workflows, coverage, preview);
    }

    @Bean
    Verifier verifier(
            ObjectProvider<FactoryCheck> checks,
            @Lazy ArtifactStore artifacts,
            @Lazy StageResults results,
            @Lazy WorkItemApi workItems,
            AcceptedFindingRepository accepted) {
        return new Verifier(checks.orderedStream().toList(), artifacts, results, workItems, accepted);
    }

    @Bean
    VerificationHistory verificationHistory(
            VerificationRepository verifications,
            @Lazy ArtifactStore artifacts,
            AcceptedFindingRepository accepted) {
        return new VerificationHistory(verifications, artifacts, accepted);
    }

    /** {@code VerificationApi}, {@code VerificationRecords}, {@code CoverageSupport} and {@code EndToEndSupport}. */
    @Bean
    VerificationAdapter verificationAdapter(CommandBus commands, QueryBus queries) {
        return new VerificationAdapter(commands, queries);
    }
}
