package dev.asf.preview.core;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.changedelivery.api.BranchChange;
import dev.asf.changedelivery.api.BranchHead;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.governance.api.GateRecord;
import dev.asf.governance.api.GateRecords;
import dev.asf.platform.kernel.Patch;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.CompiledWorkflow;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A work item and what the other contexts say about it, as a test sets it. */
final class Fakes {

    static final WorkItemId WORK = new WorkItemId(new UUID(0, 1));
    static final CodeChange CHANGE = new CodeChange("base", Patch.of("patch".getBytes(StandardCharsets.UTF_8)));
    static final CodeChange BRANCH = new CodeChange("base", Patch.of("branch".getBytes(StandardCharsets.UTF_8)));

    WorkItemStatus status = WorkItemStatus.AWAITING_APPROVAL;
    CompiledWorkflow.Result result = CompiledWorkflow.Result.CHANGE;
    GateRecords.OpenGate gate = new GateRecords.OpenGate(true, CHANGE.digest());
    CodeChange changes = CHANGE;
    BranchHead head = new BranchHead("head-1", true);
    int branchReads;

    WorkItemView workItem() {
        return new WorkItemView(
                WORK, "demo", "default", "d", status, "test", null, List.of(), 0, new WorkflowRef("simple", "2.0.0"),
                "ann", false, false);
    }

    WorkItemApi workItems() {
        return proxy(WorkItemApi.class, "find", _ -> Optional.of(workItem()));
    }

    RunApi runs() {
        return proxy(RunApi.class, "changes", _ -> Optional.ofNullable(changes));
    }

    GateRecords gates() {
        return new GateRecords() {
            @Override
            public Optional<GateRecord> find(WorkItemId workItemId) {
                return Optional.empty();
            }

            @Override
            public Optional<OpenGate> openGate(WorkItemId workItemId) {
                return Optional.ofNullable(gate);
            }
        };
    }

    ChangeDeliveryApi delivery() {
        return (ChangeDeliveryApi) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {ChangeDeliveryApi.class}, (_, method, _) -> {
                    if (method.getName().equals("branchHead")) {
                        return Optional.ofNullable(head);
                    }
                    if (method.getName().equals("branchChange")) {
                        branchReads++;
                        return Optional.ofNullable(head)
                                .map(h -> new BranchChange(h.head(), h.delivered(), BRANCH.baseCommit(), BRANCH.patch()));
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }

    Workflows workflows() {
        return new Workflows() {
            @Override
            public CompiledWorkflow current() {
                return find(null).orElseThrow();
            }

            @Override
            public Optional<CompiledWorkflow> current(dev.asf.projectworkflow.api.WorkKind kind) {
                return Optional.of(current());
            }

            @Override
            public Optional<CompiledWorkflow> find(WorkflowRef ref) {
                return Optional.of(new CompiledWorkflow(
                        "simple", "2.0.0", List.of(new CompiledWorkflow.Stage("implement", "coder")), result, null, null));
            }
        };
    }

    VersionChoice versions() {
        return new VersionChoice(runs(), gates(), delivery(), workflows());
    }

    private interface Answer {
        Object answer(Object[] arguments);
    }

    private static <T> T proxy(Class<T> type, String name, Answer answer) {
        return type.cast(Proxy.newProxyInstance(
                type.getClassLoader(), new Class<?>[] {type}, (_, method, arguments) -> {
                    if (method.getName().equals(name)) {
                        return answer.answer(arguments);
                    }
                    throw new UnsupportedOperationException(method.getName());
                }));
    }
}
