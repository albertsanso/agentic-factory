package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.util.List;
import java.util.UUID;

/** What became of a run or a merge of a task. */
public sealed interface TaskOutcome {

    record Succeeded(RunId run) implements TaskOutcome {}

    record Failed(RunId run, String reason) implements TaskOutcome {}

    record Merged(UUID merge) implements TaskOutcome {}

    record Conflicted(UUID merge, List<String> files) implements TaskOutcome {

        public Conflicted {
            files = List.copyOf(files);
            if (files.isEmpty()) {
                throw new IllegalArgumentException("A conflict is in at least one file");
            }
        }
    }

    record MergeFailed(UUID merge, String reason) implements TaskOutcome {}
}
