package dev.asf.agentworker.core;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.domain.port.Toolbox;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.ToolSpec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

class FakeToolbox implements Toolbox {

    final List<ToolCall> calls = new ArrayList<>();
    boolean broken;
    boolean closed;
    String pack;
    /** How many more times the request for the pack fails. */
    int failuresToPack;
    final List<String> packRequests = new ArrayList<>();
    /** How many more times opening fails. */
    int failuresToOpen;

    Runnable onFailureToOpen = () -> {};

    @Override
    public Session open(ClaimedRun run) {
        if (failuresToOpen > 0) {
            failuresToOpen--;
            onFailureToOpen.run();
            throw new ToolsUnavailableException("gateway down", null);
        }
        return new Session() {
            @Override
            public List<ToolSpec> tools() {
                return List.of(new ToolSpec("read_file", "Reads", Map.of("type", "object")));
            }

            @Override
            public Optional<String> contextPack(String task) {
                packRequests.add(task);
                if (failuresToPack > 0) {
                    failuresToPack--;
                    throw new ToolsUnavailableException("execution down", null);
                }
                return Optional.ofNullable(pack);
            }

            @Override
            public ToolOutput call(ToolCall call) {
                if (broken) {
                    throw new ToolsUnavailableException("sandbox lost", null);
                }
                calls.add(call);
                return new ToolOutput(call.id(), "output " + calls.size(), false);
            }

            @Override
            public void close() {
                closed = true;
            }
        };
    }
}
