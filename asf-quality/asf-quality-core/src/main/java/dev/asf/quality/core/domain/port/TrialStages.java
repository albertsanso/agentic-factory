package dev.asf.quality.core.domain.port;

/** The name of the stage in which agents of a role work, which a trial tells its agent as real work does. */
public interface TrialStages {

    String of(String role);
}
