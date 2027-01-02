package dev.asf.controlplane;

import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.model.RunbookAction;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Reads {@code <name>/<version>.yaml} of a directory. A wrong file stops the start and is named: a runbook says
 * what may be done to production.
 */
final class RunbookFiles {

    private static final Set<String> KEYS = Set.of("runbook", "version", "repository", "actions");
    private static final Set<String> ACTION_KEYS = Set.of("id", "kind", "title", "workflow", "ref", "inputs");

    private RunbookFiles() {}

    /** Empty if there is no directory. */
    static List<Runbook> read(Path directory, DeliveryTargets targets) throws IOException {
        if (!Files.isDirectory(directory)) {
            LoggerFactory.getLogger(RunbookFiles.class)
                    .info("There are no runbooks: the directory {} is missing", directory.toAbsolutePath());
            return List.of();
        }
        var runbooks = new ArrayList<Runbook>();
        for (var folder : entries(directory)) {
            if (!Files.isDirectory(folder)) {
                throw wrong(folder, "the directory holds one folder for each runbook, and no files");
            }
            for (var file : entries(folder)) {
                runbooks.add(runbook(folder.getFileName().toString(), file, targets));
            }
        }
        requireDistinctActions(runbooks, directory);
        return runbooks;
    }

    private static Runbook runbook(String folder, Path file, DeliveryTargets targets) throws IOException {
        var name = file.getFileName().toString();
        if (!name.endsWith(".yaml") || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw wrong(file, "a version is a file such as 1.0.0.yaml");
        }
        var top = map(file, load(file), KEYS, "the file");
        var runbook = text(file, top, "runbook");
        var version = text(file, top, "version");
        if (!runbook.equals(folder) || !name.equals(version + ".yaml")) {
            throw wrong(file, "'runbook' and 'version' must be the names of the folder and the file");
        }
        var repository = text(file, top, "repository");
        if (targets.find(repository).isEmpty()) {
            throw wrong(file, "the repository '" + repository + "' has no github setting, so no workflow can be "
                    + "started in it");
        }
        if (!(top.get("actions") instanceof List<?> listed)) {
            throw wrong(file, "'actions' must be a list");
        }
        try {
            var actions = new ArrayList<RunbookAction>();
            for (var entry : listed) {
                actions.add(action(file, entry));
            }
            return Runbook.of(runbook, version, repository, actions);
        } catch (IllegalArgumentException e) {
            throw wrong(file, e.getMessage());
        }
    }

    private static RunbookAction action(Path file, Object value) {
        var action = map(file, value, ACTION_KEYS, "an action");
        var kind = switch (String.valueOf(action.get("kind"))) {
            case "rollback" -> RunbookAction.Kind.ROLLBACK;
            case "other" -> RunbookAction.Kind.OTHER;
            default -> null;
        };
        var inputs = new LinkedHashMap<String, String>();
        if (action.get("inputs") != null) {
            if (!(action.get("inputs") instanceof Map<?, ?> given)) {
                throw wrong(file, "'inputs' must map names to texts");
            }
            given.forEach((key, input) -> {
                if (!(key instanceof String named) || !(input instanceof String text)) {
                    throw wrong(file, "'inputs' must map names to texts; quote numbers and true or false");
                }
                inputs.put(named, text);
            });
        }
        return new RunbookAction(
                text(file, action, "id"), kind, text(file, action, "title"), text(file, action, "workflow"),
                text(file, action, "ref"), inputs);
    }

    /** A report names an action by its id alone. */
    private static void requireDistinctActions(List<Runbook> runbooks, Path directory) {
        var owners = new HashMap<String, String>();
        for (var runbook : runbooks) {
            for (var action : runbook.actions()) {
                var other = owners.put(runbook.repository() + "/" + action.id(), runbook.name());
                if (other != null && !other.equals(runbook.name())) {
                    throw wrong(directory, "the runbooks '%s' and '%s' of one repository both have the action '%s'"
                            .formatted(other, runbook.name(), action.id()));
                }
            }
        }
    }

    private static List<Path> entries(Path directory) throws IOException {
        try (var entries = Files.list(directory)) {
            return entries.filter(entry -> !entry.getFileName().toString().startsWith("."))
                    .sorted()
                    .toList();
        }
    }

    private static Object load(Path file) throws IOException {
        var options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(Files.readString(file));
        } catch (YAMLException e) {
            throw wrong(file, "it is not valid YAML");
        }
    }

    private static Map<?, ?> map(Path file, Object value, Set<String> keys, String what) {
        if (!(value instanceof Map<?, ?> map) || !keys.containsAll(map.keySet())) {
            throw wrong(file, what + " holds " + String.join(", ", keys.stream().sorted().toList())
                    + " and nothing else");
        }
        return map;
    }

    private static String text(Path file, Map<?, ?> map, String key) {
        if (!(map.get(key) instanceof String text)) {
            throw wrong(file, "'" + key + "' must be a text");
        }
        return text;
    }

    private static IllegalStateException wrong(Path file, String problem) {
        return new IllegalStateException(file.toAbsolutePath() + ": " + problem);
    }
}
