package dev.asf.governance.persistence.gate;

import dev.asf.governance.api.GateDecided;
import dev.asf.governance.api.GateRequested;
import dev.asf.governance.core.domain.event.GateDecidedEvent;
import dev.asf.governance.core.domain.event.GateRequestedEvent;
import dev.asf.governance.core.domain.model.Decision;
import dev.asf.governance.core.domain.model.Evidence;
import dev.asf.governance.core.domain.model.Gate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.albertsanso.commons.event.Event;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Repository
public class GateRepositoryJpa implements GateRepository {

    private final GateRepositoryHelper gates;
    private final GateDecisionRepositoryHelper decisions;
    private final JsonMapper json;
    private final Outbox outbox;

    GateRepositoryJpa(
            GateRepositoryHelper gates, GateDecisionRepositoryHelper decisions, JsonMapper json, Outbox outbox) {
        this.gates = gates;
        this.decisions = decisions;
        this.json = json;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void insertIfAbsent(Gate gate) {
        var inserted = gates.insertIfAbsent(
                gate.id(),
                gate.workItemId().value(),
                gate.stage(),
                gate.runId().value(),
                gate.requester(),
                gate.tier().level(),
                String.join(",", gate.requiredRoles()),
                gate.subject().name(),
                gate.changeDigest(),
                json.writeValueAsString(gate.evidence()),
                gate.openedAt(),
                gate.needsSignature());
        if (inserted == 1) {
            publish(gate);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Gate> find(UUID id) {
        return gates.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Gate> findOpen() {
        return gates.findByStatusOrderByOpenedAtAscIdAsc(GateStatus.OPEN).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Gate> findByWorkItem(WorkItemId workItemId) {
        return gates.findByWorkItemIdOrderByOpenedAtDescIdDesc(workItemId.value()).stream()
                .map(this::toDomain)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<WorkItemId> withChangesRequested(Collection<WorkItemId> workItemIds) {
        return gates.findWithChangesRequested(workItemIds.stream().map(WorkItemId::value).toArray(UUID[]::new)).stream()
                .map(WorkItemId::new)
                .collect(Collectors.toSet());
    }

    /** The lock makes the decisions about one gate take turns, so the last approval is recorded once. */
    @Override
    @Transactional
    public boolean update(UUID id, Consumer<Gate> change) {
        var row = gates.findByIdForUpdate(id);
        row.ifPresent(jpa -> {
            var gate = toDomain(jpa);
            change.accept(gate);
            // Only the status of a gate changes; what it was opened with stays.
            jpa.status = gate.status();
            for (var decision : gate.decisions()) {
                decisions.insert(
                        gate.id(),
                        decision.role(),
                        decision.approver(),
                        decision.approved(),
                        decision.comment(),
                        decision.changeDigest(),
                        decision.decidedAt(),
                        decision.meaning());
            }
            publish(gate);
        });
        return row.isPresent();
    }

    private Gate toDomain(GateJPA jpa) {
        return Gate.createExisting(
                jpa.id,
                new WorkItemId(jpa.workItemId),
                jpa.stage,
                new RunId(jpa.runId),
                jpa.requester,
                new RiskTier(jpa.tier),
                List.of(jpa.requiredRoles.split(",")),
                jpa.subject,
                jpa.changeDigest,
                json.readValue(jpa.evidence, Evidence.class),
                jpa.openedAt,
                jpa.status,
                decisions.findByGateIdOrderByDecidedAtAscRoleAsc(jpa.id).stream()
                        .map(d -> new Decision(
                                d.role, d.approver, d.approved, d.comment, d.changeDigest, d.decidedAt,
                                d.meaning))
                        .toList(),
                jpa.needsSignature);
    }

    private void publish(Gate gate) {
        gate.getEvents().stream().map(GateRepositoryJpa::published).forEach(outbox::append);
    }

    /** What other contexts see. The outbox stores these records, so their shape and name must stay stable. */
    private static DomainEvent published(Event event) {
        return switch (event) {
            case GateRequestedEvent e -> new GateRequested(e.gateId(), e.workItemId(), e.stage());
            case GateDecidedEvent e -> new GateDecided(
                    e.gateId(),
                    e.workItemId(),
                    e.stage(),
                    e.runId(),
                    e.approved(),
                    e.approver(),
                    e.comment(),
                    e.openedAt(),
                    e.signed());
            default -> throw new IllegalStateException("No published form of " + event.getClass());
        };
    }
}
