package dev.asf.agentworker.core.domain.port;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.ToolsUnavailableException;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.ToolSpec;
import java.util.List;
import java.util.Optional;

/** Opens the tools that a run may use. All methods throw {@link ToolsUnavailableException}. */
public interface Toolbox {

    Session open(ClaimedRun run);

    interface Session extends AutoCloseable {

        List<ToolSpec> tools();

        /**
         * What the run should know about its repository before it starts on {@code task}, the instructions of the
         * run. Empty if it gets nothing.
         */
        Optional<String> contextPack(String task);

        /** A mistake by the agent is an output with {@code error} set, not an exception. */
        ToolOutput call(ToolCall call);

        @Override
        void close();
    }
}
