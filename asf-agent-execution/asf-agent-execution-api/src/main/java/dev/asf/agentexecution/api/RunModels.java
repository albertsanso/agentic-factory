package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.util.Optional;

/** The model that the agent version of a run names. */
public interface RunModels {

    /** Empty if there is no such run. */
    Optional<Model> ofRun(RunId id);

    record Model(String model, String effort) {}
}
