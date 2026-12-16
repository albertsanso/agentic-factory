package dev.asf.agentexecution.core;

import java.util.UUID;

/** What the gateway is to do with a tool call that it asked for. */
public sealed interface ToolCallAdmission {

    /** Run the tool, then report how it ended for this ID. */
    record Admitted(UUID id) implements ToolCallAdmission {}

    record Denied(String reason) implements ToolCallAdmission {}

    /** The call with this key has finished: answer with its result and run nothing. */
    record Replay(String result, boolean error) implements ToolCallAdmission {}

    /** A call with this key was admitted, and what it did is not known: run nothing. */
    record Unknown() implements ToolCallAdmission {}
}
