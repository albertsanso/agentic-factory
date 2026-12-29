package dev.asf.controlplane;

import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.WorkflowDescription;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.WorkflowDefinition;
import dev.asf.projectworkflow.core.domain.model.WorkflowResult;
import dev.asf.projectworkflow.core.domain.port.WorkflowText;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

/** Writes what {@link WorkflowFiles} reads. A setting that has no value is left out. */
class WorkflowFileText implements WorkflowText {

    @Override
    public String write(WorkflowDefinition definition, WorkflowDescription description) {
        var file = new LinkedHashMap<String, Object>();
        file.put("workflow", definition.ref().name());
        file.put("version", definition.ref().version());
        if (description != null) {
            file.put("description", ordered("title", description.title(), "use", description.use()));
        }
        if (definition.result() != WorkflowResult.CHANGE) {
            file.put("result", definition.result().text());
        }
        if (definition.feedbackTo() != null) {
            file.put("feedback-to", definition.feedbackTo());
        }
        var iterations = definition.iterations();
        if (iterations != null) {
            var rules = ordered(
                    "required", iterations.required(),
                    "scope-approvers", iterations.scopeApprovers(),
                    "change-approvers", iterations.changeApprovers());
            if (iterations.signature()) {
                rules.put("signature", true);
            }
            file.put("iterations", rules);
        }
        var release = definition.release();
        if (release != null) {
            var rules = ordered("approvers", release.approvers());
            if (release.signature()) {
                rules.put("signature", true);
            }
            if (release.auditPack()) {
                rules.put("audit-pack", true);
            }
            file.put("release", rules);
        }
        file.put("stages", definition.stages().stream().map(WorkflowFileText::stage).toList());

        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setIndicatorIndent(2);
        options.setIndentWithIndicator(true);
        options.setAllowUnicode(true);
        return new Yaml(options).dump(file);
    }

    private static Map<String, Object> stage(Stage stage) {
        var written = ordered("id", stage.id(), "agent", stage.agentRole());
        if (stage.tasks() != null) {
            written.put("tasks", ordered("max-parallel", stage.tasks().maxParallel()));
        }
        if (stage.rework() != null) {
            written.put("rework", ordered("stage", stage.rework().stage(), "max-rounds", stage.rework().maxRounds()));
        }
        var exit = stage.exit();
        if (exit != null) {
            var criteria = new LinkedHashMap<String, Object>();
            if (!exit.checks().isEmpty()) {
                criteria.put("checks", exit.checks());
            }
            criteria.put("fail-on", exit.failOn());
            if (exit.minCoverage() != null) {
                criteria.put("min-coverage", exit.minCoverage());
            }
            written.put("exit", criteria);
        }
        if (stage.gate() != null) {
            var approvers = new TreeMap<String, Integer>();
            stage.gate().approvers().forEach((role, tier) -> approvers.put(role, level(tier)));
            var gate = ordered("return-to", stage.gate().returnTo());
            if (stage.gate().signature()) {
                gate.put("signature", true);
            }
            gate.put("approvers", approvers);
            written.put("gate", gate);
        }
        return written;
    }

    private static int level(RiskTier tier) {
        return tier.level();
    }

    private static Map<String, Object> ordered(Object... keysAndValues) {
        var map = new LinkedHashMap<String, Object>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }
}
