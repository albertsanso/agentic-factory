package dev.asf.quality.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.platform.kernel.ChangedFile;
import dev.asf.platform.kernel.PatchReader;
import dev.asf.platform.kernel.QualityCheck;
import dev.asf.quality.core.domain.model.CheckContext;
import dev.asf.quality.core.domain.model.CheckResult;
import dev.asf.quality.core.domain.model.Criterion;
import dev.asf.quality.core.domain.model.QualityRules;
import dev.asf.quality.core.domain.port.FactoryCheck;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Holds a change that touches anything but test code. It answers with a criterion and never with a finding, as a
 * person can accept a finding. A file that the change leaves as the last change imported from the branch of the
 * pull request had it is what a person committed there, and does not count.
 */
public class TestOnlyCheck implements FactoryCheck {

    private static final int MOST_NAMES = 20;

    private final QualityRules rules;
    private final StageResults results;

    public TestOnlyCheck(QualityRules rules, StageResults results) {
        this.rules = rules;
        this.results = results;
    }

    @Override
    public Set<QualityCheck> covers() {
        return Set.of(QualityCheck.TEST_ONLY);
    }

    @Override
    public CheckResult run(CheckContext context) {
        var others = context.change().map(change -> others(context, change)).orElse(List.of());
        var measured = others.isEmpty()
                ? "no other file"
                : others.stream().limit(MOST_NAMES).collect(Collectors.joining(", "))
                        + (others.size() > MOST_NAMES ? " and %d more".formatted(others.size() - MOST_NAMES) : "");
        return new CheckResult(
                List.of(),
                List.of(new Criterion(
                        QualityCheck.TEST_ONLY.label(), "changes to test code only", measured, others.isEmpty())),
                null);
    }

    /** The changed files that are not test code and that no person left like this. */
    private List<String> others(CheckContext context, CodeChange change) {
        var files = files(change).stream()
                .filter(file -> !file.ordinary() || !rules.isTestCode(file.path()))
                .toList();
        if (files.isEmpty()) {
            return List.of();
        }
        var imported = results.importedChange(context.workItemId()).orElse(null);
        Map<String, ChangedFile> ofPeople = imported == null
                ? Map.of()
                : files(imported).stream().collect(Collectors.toMap(ChangedFile::path, Function.identity()));
        return files.stream()
                .filter(file -> !(file.equals(ofPeople.get(file.path()))
                        && PatchReader.sameResult(change.patch(), imported.patch(), file.path())))
                .map(ChangedFile::path)
                .toList();
    }

    private static List<ChangedFile> files(CodeChange change) {
        return PatchReader.read(change.patch())
                .orElseThrow(() -> new CheckBrokenException("The check 'test-only' cannot read the change"));
    }
}
