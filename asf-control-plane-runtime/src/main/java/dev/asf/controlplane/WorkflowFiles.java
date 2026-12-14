package dev.asf.controlplane;

import dev.asf.projectworkflow.core.DeclaredWorkflow;
import dev.asf.projectworkflow.core.InvalidWorkflowException;
import dev.asf.projectworkflow.core.domain.model.Rework;
import dev.asf.projectworkflow.core.domain.model.Stage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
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
        requireKeys(content, file, Set.of("workflow", "version", "stages"), Set.of());
        var stages = list(content.get("stages"), file, "'stages'");
        var declared = new ArrayList<Stage>();
        for (int i = 0; i < stages.size(); i++) {
            declared.add(stage(file, i + 1, stages.get(i)));
        }
        return new DeclaredWorkflow(
                file, text(content, "workflow", file), text(content, "version", file), declared);
    }

    private static Stage stage(String file, int position, Object value) {
        var numbered = "%s: Stage %d".formatted(file, position);
        var content = mapping(value, numbered, "the stage");
        // By its ID where it has one, which says more than its position.
        var where = content.get("id") instanceof String id ? "%s: Stage '%s'".formatted(file, id) : numbered;
        requireKeys(content, where, Set.of("id", "agent"), Set.of("rework"));
        Rework rework = null;
        if (content.containsKey("rework")) {
            var declared = mapping(content.get("rework"), where, "'rework'");
            requireKeys(declared, where + ": 'rework'", Set.of("stage", "max-rounds"), Set.of());
            if (!(declared.get("max-rounds") instanceof Integer rounds)) {
                throw new InvalidWorkflowException(where + ": 'max-rounds' must be a whole number");
            }
            rework = new Rework(text(declared, "stage", where), rounds);
        }
        return new Stage(text(content, "id", where), text(content, "agent", where), rework);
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
