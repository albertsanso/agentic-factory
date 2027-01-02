package dev.asf.operations.core.domain.port;

import java.util.Map;

/** The workflows of the platform that act on production. */
public interface ProductionWorkflows {

    /**
     * Gets what is needed to start one, which can be asked again. Throws {@code WorkflowRefused} if the factory may
     * never start one here, and another exception if it cannot be asked now.
     */
    Start prepare(String repository);

    interface Start {

        /** Asks once. Throws {@code WorkflowRefused} or {@code WorkflowOutcomeUnknown}. */
        void send(String workflow, String ref, Map<String, String> inputs);
    }
}
