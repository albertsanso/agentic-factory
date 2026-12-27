package dev.asf.execution.core.domain.model;

import java.time.Duration;
import java.util.List;

/** The command that starts an application, the path that answers once it is ready, and the time that it has. */
public record ApplicationStart(List<String> command, String ready, Duration timeout) {

    public ApplicationStart {
        command = command == null ? List.of() : List.copyOf(command);
    }
}
