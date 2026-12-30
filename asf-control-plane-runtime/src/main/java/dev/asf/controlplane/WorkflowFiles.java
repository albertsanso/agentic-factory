package dev.asf.controlplane;

import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.projectworkflow.core.InvalidWorkflowException;
import dev.asf.projectworkflow.core.WorkflowDescription;
import dev.asf.projectworkflow.core.domain.model.Exit;
import dev.asf.projectworkflow.core.domain.model.Gate;
import dev.asf.projectworkflow.core.domain.model.IterationRules;
import dev.asf.projectworkflow.core.domain.model.ReleaseRules;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import dev.asf.projectworkflow.core.domain.model.Tasks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads every {@code *.yaml} of a directory as one workflow definition. It checks the form of each file and
 * nothing else: a key that it does not know is an error, so that no setting is silently left out.
 */
final class WorkflowFiles {

    private WorkflowFiles() {}

    static List<DeclaredWorkflow> read(Path directory) throws IOException {
        if (!Files.isDirectory(directory)) {
            throw new NoSuchFileException(
                    directory.toAbsolutePath().toString(), null, "the directory of the workflows is missing");
        }
        var files = new ArrayList<Path>();
        try (var found = Files.newDirectoryStream(directory, "*.yaml")) {
            found.forEach(files::add);
        }
        files.sort(null);
        var declared = new ArrayList<DeclaredWorkflow>();
        for (var file : files) {
            declared.add(workflow(file.getFileName().toString(), Files.readString(file)));
        }
        return declared;
    }

    private static DeclaredWorkflow workflow(String file, String text) {
        var content = mapping(load(file, text), file, "the file");
        requireKeys(content, file, Set.of("workflow", "version", "stages"), Set.of("result", "feedback-to", "description", "iterations", "release"));
        var stages = list(content.get("stages"), file, "'stages'");
        var declared = new ArrayList<Stage>();
        for (int i = 0; i < stages.size(); i++) {
            declared.add(stage(file, i + 1, stages.get(i)));
        }
        return new DeclaredWorkflow(
                file,
                text(content, "workflow", file),
                text(content, "version", file),
                declared,
                content.containsKey("result") ? text(content, "result", file) : null,
                content.containsKey("feedback-to") ? text(content, "feedback-to", file) : null,
                content.containsKey("description") ? description(file, content.get("description")) : null,
                content.containsKey("iterations") ? iterations(file, content.get("iterations")) : null,
                content.containsKey("release") ? release(file, content.get("release")) : null);
    }

    /** Those who approve a scope also approve its changes, unless the file names others. */
    private static IterationRules iterations(String file, Object value) {
        var where = file + ": 'iterations'";
        var declared = mapping(value, file, "'iterations'");
        requireKeys(declared, where, Set.of(), Set.of("required", "scope-approvers", "change-approvers", "signature"));
        var must = flag(declared, "required", where);
        var scope = roles(declared, "scope-approvers", where);
        return new IterationRules(
                must,
                scope,
                declared.containsKey("change-approvers") ? roles(declared, "change-approvers", where) : scope,
                flag(declared, "signature", where));
    }

    private static ReleaseRules release(String file, Object value) {
        var where = file + ": 'release'";
        var declared = mapping(value, file, "'release'");
        requireKeys(declared, where, Set.of("approvers"), Set.of("signature", "audit-pack"));
        return new ReleaseRules(
                roles(declared, "approvers", where),
                flag(declared, "signature", where),
                flag(declared, "audit-pack", where));
    }

    /** False where the setting is left out. */
    private static boolean flag(Map<?, ?> declared, String key, String where) {
        var value = declared.containsKey(key) ? declared.get(key) : Boolean.FALSE;
        if (!(value instanceof Boolean flag)) {
            throw new InvalidWorkflowException("%s: '%s' must be true or false".formatted(where, key));
        }
        return flag;
    }

    private static List<String> roles(Map<?, ?> declared, String key, String where) {
        if (!declared.containsKey(key)) {
            return List.of();
        }
        var roles = new ArrayList<String>();
        for (var role : list(declared.get(key), where, "'" + key + "'")) {
            if (!(role instanceof String name)) {
                throw new InvalidWorkflowException("%s: '%s' has a role that is no text: %s".formatted(where, key, role));
            }
            roles.add(name);
        }
        return roles;
    }

    /** Not part of what is published. */
    private static WorkflowDescription description(String file, Object value) {
        var declared = mapping(value, file, "'description'");
        requireKeys(declared, file + ": 'description'", Set.of("title", "use"), Set.of());
        return new WorkflowDescription(
                text(declared, "title", file).strip(), text(declared, "use", file).strip());
    }

    private static Stage stage(String file, int position, Object value) {
        var numbered = "%s: Stage %d".formatted(file, position);
        var content = mapping(value, numbered, "the stage");
        // By its ID where it has one, which says more than its position.
        var where = content.get("id") instanceof String id ? "%s: Stage '%s'".formatted(file, id) : numbered;
        requireKeys(content, where, Set.of("id", "agent"), Set.of("rework", "gate", "exit", "tasks"));
        Rework rework = null;
        if (content.containsKey("rework")) {
            var declared = mapping(content.get("rework"), where, "'rework'");
            requireKeys(declared, where + ": 'rework'", Set.of("stage", "max-rounds"), Set.of());
            if (!(declared.get("max-rounds") instanceof Integer rounds)) {
                throw new InvalidWorkflowException(where + ": 'max-rounds' must be a whole number");
            }
            rework = new Rework(text(declared, "stage", where), rounds);
        }
        var gate = content.containsKey("gate") ? gate(where, content.get("gate")) : null;
        var exit = content.containsKey("exit") ? exit(where, content.get("exit")) : null;
        var tasks = content.containsKey("tasks") ? tasks(where, content.get("tasks")) : null;
        return new Stage(text(content, "id", where), text(content, "agent", where), rework, gate, exit, tasks);
    }

    private static Tasks tasks(String where, Object value) {
        var declared = mapping(value, where, "'tasks'");
        requireKeys(declared, where + ": 'tasks'", Set.of("max-parallel"), Set.of());
        if (!(declared.get("max-parallel") instanceof Integer limit)) {
            throw new InvalidWorkflowException(where + ": 'max-parallel' must be a whole number");
        }
        return new Tasks(limit);
    }

    private static Exit exit(String where, Object value) {
        var declared = mapping(value, where, "'exit'");
        requireKeys(declared, where + ": 'exit'", Set.of("fail-on"), Set.of("checks", "min-coverage"));
        var checks = new ArrayList<String>();
        if (declared.containsKey("checks")) {
            for (var check : list(declared.get("checks"), where, "'checks'")) {
                if (!(check instanceof String name)) {
                    throw new InvalidWorkflowException("%s: a check must be a text: %s".formatted(where, check));
                }
                checks.add(name);
            }
        }
        Integer coverage = null;
        if (declared.containsKey("min-coverage")) {
            if (!(declared.get("min-coverage") instanceof Integer percent)) {
                throw new InvalidWorkflowException(where + ": 'min-coverage' must be a whole number");
            }
            coverage = percent;
        }
        return new Exit(checks, text(declared, "fail-on", where), coverage);
    }

    private static Gate gate(String where, Object value) {
        var declared = mapping(value, where, "'gate'");
        requireKeys(declared, where + ": 'gate'", Set.of("return-to", "approvers"), Set.of("signature"));
        var approvers = new LinkedHashMap<String, RiskTier>();
        mapping(declared.get("approvers"), where, "'approvers'").forEach((role, tier) -> {
            if (!(role instanceof String name)) {
                throw new InvalidWorkflowException("%s: an approver role must be a text: %s".formatted(where, role));
            }
            if (!(tier instanceof Integer level)
                    || level < RiskTier.LOWEST.level()
                    || level > RiskTier.HIGHEST.level()) {
                throw new InvalidWorkflowException(
                        "%s: the approver role '%s' needs a tier from 0 to 3".formatted(where, name));
            }
            approvers.put(name, new RiskTier(level));
        });
        return new Gate(
                text(declared, "return-to", where), approvers, flag(declared, "signature", where + ": 'gate'"));
    }

    private static Object load(String file, String text) {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (YAMLException e) {
            throw new InvalidWorkflowException("%s: %s".formatted(file, e.getMessage()), e);
        }
    }

    private static Map<?, ?> mapping(Object value, String where, String what) {
        if (value instanceof Map<?, ?> mapping) {
            return mapping;
        }
        throw new InvalidWorkflowException("%s: %s must be a list of keys and values".formatted(where, what));
    }

    private static List<?> list(Object value, String where, String what) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw new InvalidWorkflowException("%s: %s must be a list".formatted(where, what));
    }

    private static String text(Map<?, ?> content, String key, String where) {
        if (content.get(key) instanceof String text) {
            return text;
        }
        throw new InvalidWorkflowException("%s: '%s' must be a text".formatted(where, key));
    }

    private static void requireKeys(Map<?, ?> content, String where, Set<String> required, Set<String> optional) {
        for (var key : content.keySet()) {
            if (!required.contains(key) && !optional.contains(key)) {
                throw new InvalidWorkflowException("%s: unknown setting '%s'".formatted(where, key));
            }
        }
        var missing = new LinkedHashSet<>(required);
        missing.removeAll(content.keySet());
        if (!missing.isEmpty()) {
            throw new InvalidWorkflowException("%s: '%s' is missing"
                    .formatted(where, String.join("', '", missing.stream().sorted().toList())));
        }
    }
}
