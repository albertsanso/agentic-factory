package dev.asf.operations.core.domain.model;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * One thing that may be done on production: to start a workflow of the repository. An input is a literal, or
 * {@code ${previousCommit}} or {@code ${deployedCommit}}, which the factory fills in.
 */
public record RunbookAction(
        String id, Kind kind, String title, String workflow, String ref, Map<String, String> inputs) {

    public static final String PREVIOUS_COMMIT = "${previousCommit}";
    public static final String DEPLOYED_COMMIT = "${deployedCommit}";

    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern WORKFLOW = Pattern.compile("[A-Za-z0-9._-]+\\.ya?ml");
    private static final Pattern REF = Pattern.compile("[A-Za-z0-9._/-]+");
    private static final Pattern INPUT = Pattern.compile("[A-Za-z_][A-Za-z0-9_-]*");

    public enum Kind {
        ROLLBACK,
        OTHER
    }

    public RunbookAction {
        require(id != null && id.length() <= 40 && ID.matcher(id).matches(),
                "the id of an action must have a-z, 0-9 and single hyphens, at most 40 characters");
        require(kind != null, "action '" + id + "' needs the kind rollback or other");
        require(title != null && !title.isBlank() && title.length() <= 200,
                "action '" + id + "' needs a title of at most 200 characters");
        require(workflow != null && WORKFLOW.matcher(workflow).matches(),
                "action '" + id + "' needs the file name of a workflow, such as deploy.yml");
        require(ref != null && REF.matcher(ref).matches() && !ref.contains(".."),
                "action '" + id + "' needs the ref of the workflow, such as main");
        inputs = Collections.unmodifiableMap(new TreeMap<>(inputs));
        // As many as GitHub takes.
        require(inputs.size() <= 10, "action '" + id + "' has more than 10 inputs");
        for (var input : inputs.entrySet()) {
            var value = input.getValue();
            require(INPUT.matcher(input.getKey()).matches() && value != null && value.length() <= 1_000,
                    "action '" + id + "' has an input without a plain name and a text");
            require(value.equals(PREVIOUS_COMMIT) || value.equals(DEPLOYED_COMMIT) || !value.contains("${"),
                    "action '" + id + "': an input is a literal, " + PREVIOUS_COMMIT + " or " + DEPLOYED_COMMIT);
        }
    }

    private static void require(boolean holds, String otherwise) {
        if (!holds) {
            throw new IllegalArgumentException(otherwise);
        }
    }
}
