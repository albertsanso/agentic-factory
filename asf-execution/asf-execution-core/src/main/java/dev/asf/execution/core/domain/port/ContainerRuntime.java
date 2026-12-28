package dev.asf.execution.core.domain.port;

import dev.asf.execution.core.domain.model.Application;
import dev.asf.execution.core.domain.model.ApplicationRequest;
import dev.asf.execution.core.domain.model.ApplicationResponse;
import java.time.Duration;
import dev.asf.execution.core.domain.model.RawResult;
import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.EgressRecord;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public interface ContainerRuntime {

    String WORKSPACE = "/workspace/repo";

    /** {@code NO_PROXY} of a container behind a proxy: what a program in it reaches in the container itself. */
    String NOT_PROXIED = "localhost,127.0.0.1";

    /**
     * Without {@code egress} the container has no network. With it, its only way out is a proxy of its own that
     * lets through the listed hosts, as {@code host} or {@code host:port}.
     */
    void start(String name, String image, String baseCommit, List<String> egress);

    /**
     * As {@link #start}, with a way in to the application: a door beside the container, the only thing that reaches
     * {@code application.port()}. No port is published. The container, its door and its proxy live for
     * {@code application.lifetime()}.
     */
    default void startPreview(
            String name, String image, String baseCommit, List<String> egress, Application application) {
        throw new UnsupportedOperationException();
    }

    /**
     * Passes a request to the application of a container that has a door. It is made once. A {@code SandboxFailure} if
     * it cannot be made or the application gives no usable answer.
     */
    default ApplicationResponse request(String name, ApplicationRequest request) {
        throw new UnsupportedOperationException();
    }

    /** The base commit given at the start, or empty if the container does not exist. */
    Optional<String> baseCommit(String name);

    void upload(String name, Path directory);

    ProgramResult run(String name, Program command);

    /** As {@link #run}, with input and output as bytes, for what must not be decoded, such as a patch. */
    RawResult runRaw(String name, List<String> command, byte[] stdin, Duration timeout, int maxOutputBytes);

    /** The requests that left the container through its proxy since the last call; empty without a proxy. */
    List<EgressRecord> egress(String name);

    /** Does nothing if the container does not exist. */
    void remove(String name);

    /** Whether what runs the containers answers, so that a sandbox could be started. */
    boolean answers();
}
