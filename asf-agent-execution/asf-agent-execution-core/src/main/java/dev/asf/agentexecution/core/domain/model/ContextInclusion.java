package dev.asf.agentexecution.core.domain.model;

/** Whether a part is in the pack as a whole, with its beginning only, or not at all. */
public enum ContextInclusion {
    INCLUDED,
    CUT,
    LEFT_OUT
}
