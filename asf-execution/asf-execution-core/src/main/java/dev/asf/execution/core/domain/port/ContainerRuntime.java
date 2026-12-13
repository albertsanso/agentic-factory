package dev.asf.execution.core.domain.port;

import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import java.nio.file.Path;
import java.util.Optional;

public interface ContainerRuntime {

    String WORKSPACE = "/workspace/repo";

    void start(String name, String image, String baseCommit);

    /** The base commit given at the start, or empty if the container does not exist. */
    Optional<String> baseCommit(String name);

    void upload(String name, Path directory);

    ProgramResult run(String name, Program command);

    /** Does nothing if the container does not exist. */
    void remove(String name);
}
