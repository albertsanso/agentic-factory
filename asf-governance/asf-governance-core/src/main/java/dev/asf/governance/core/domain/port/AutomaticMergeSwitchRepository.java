package dev.asf.governance.core.domain.port;

import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import java.util.Optional;

/** The changes of the switch, which are only ever added. */
public interface AutomaticMergeSwitchRepository {

    /** The one that counts; empty if the switch was never used. It is read from storage each time. */
    Optional<AutomaticMergeSwitch> latest();

    /**
     * Stores the change and publishes the events it recorded, in one transaction. False, having stored nothing, if
     * there is one with its sequence.
     */
    boolean add(AutomaticMergeSwitch change);
}
