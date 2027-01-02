package dev.asf.operations.core;

import dev.asf.governance.api.GateApi;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.model.Proposal;
import dev.asf.operations.core.domain.model.Runbook;
import dev.asf.operations.core.domain.model.RunbookAction;
import dev.asf.operations.core.domain.port.RunbookRepository;
import dev.asf.platform.kernel.CanonicalJson;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkItemApi;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Which action of the approved runbooks is proposed for an incident, and the gate about it. Nothing an agent or an
 * alert says reaches an input: a report only names one action, and the factory fills the rest.
 */
public class ActionProposals {

    private static final String ON_CALL = "on-call";
    private static final String STAGE = "analyse";
    private static final Pattern ID = Pattern.compile("[a-z0-9-]{1,40}");

    private final RunbookRepository runbooks;
    private final GateApi gates;
    private final WorkItemApi workItems;

    public ActionProposals(RunbookRepository runbooks, GateApi gates, WorkItemApi workItems) {
        this.runbooks = runbooks;
        this.gates = gates;
        this.workItems = workItems;
    }

    private record Choice(Runbook runbook, RunbookAction action, Map<String, String> inputs) {}

    /** Whether a rollback could be proposed, as after a regression without a report. */
    public boolean hasRollback(Incident incident) {
        return choose(incident, null).isPresent();
    }

    /**
     * Proposes the action that {@code named} says, or else, after a regression, the rollback. Records a refusal of a
     * name that no approved runbook has. Answers whether something is proposed; the caller stores the incident.
     */
    public boolean propose(Incident incident, String named, UUID run) {
        var choice = choose(incident, named);
        if (named != null && !named.isBlank()
                && choice.map(found -> !found.action().id().equals(named)).orElse(true)
                && counting(incident).noneMatch(found -> found.action().id().equals(named))) {
            incident.actionRefused(ID.matcher(named).matches() ? named : "(not an ID)");
        }
        if (choice.isEmpty()) {
            return false;
        }
        var chosen = choice.get();
        var content = new LinkedHashMap<String, Object>();
        content.put("incident", incident.id().toString());
        content.put("runbook", chosen.runbook().digest());
        content.put("action", chosen.action().id());
        content.put("inputs", chosen.inputs());
        incident.propose(new Proposal(
                UUID.nameUUIDFromBytes(
                        ("action:" + incident.id() + ":" + run).getBytes(StandardCharsets.UTF_8)),
                run,
                chosen.runbook().name(),
                chosen.runbook().version(),
                chosen.action().id(),
                chosen.action().title(),
                chosen.action().workflow(),
                chosen.action().ref(),
                chosen.inputs(),
                digest(CanonicalJson.write(content)),
                false));
        return true;
    }

    /** Opens the gate of the proposal of the incident. Repeating it opens none. */
    public void openGate(Incident incident) {
        var proposal = incident.analysis().proposal();
        var workItem = new WorkItemId(incident.analysis().workItem());
        var report = incident.analysis().report();
        var stage = workItems.find(workItem).map(item -> item.stage()).orElse(null);
        gates.openAction(
                proposal.gateId(),
                workItem,
                stage == null ? STAGE : stage,
                new RunId(proposal.run()),
                new GateApi.ProposedAction(
                        proposal.digest(),
                        ON_CALL,
                        proposal.title(),
                        proposal.describe(),
                        report == null ? null : report.summary(),
                        report == null ? null : "sre"));
    }

    private Stream<Choice> counting(Incident incident) {
        return Runbook.counting(runbooks.all(), incident.repository()).stream()
                .flatMap(runbook -> runbook.actions().stream().map(action -> new Choice(runbook, action, Map.of())));
    }

    private Optional<Choice> choose(Incident incident, String named) {
        var all = counting(incident).toList();
        var chosen = all.stream()
                .filter(choice -> choice.action().id().equals(named))
                .findFirst();
        if (chosen.isEmpty() && !incident.analysis().signals().isEmpty()) {
            chosen = all.stream()
                    .filter(choice -> choice.action().kind() == RunbookAction.Kind.ROLLBACK)
                    .findFirst();
        }
        return chosen.flatMap(choice -> filled(incident, choice));
    }

    /** Empty if an input needs a commit that is not known. */
    private static Optional<Choice> filled(Incident incident, Choice choice) {
        var deployments = incident.analysis().deployments();
        var latest = deployments.isEmpty() ? null : deployments.getFirst();
        var inputs = new LinkedHashMap<String, String>();
        for (var input : choice.action().inputs().entrySet()) {
            var value = switch (input.getValue()) {
                case RunbookAction.PREVIOUS_COMMIT -> latest == null ? null : latest.previousCommit();
                case RunbookAction.DEPLOYED_COMMIT -> latest == null ? null : latest.commit();
                default -> input.getValue();
            };
            if (value == null) {
                return Optional.empty();
            }
            inputs.put(input.getKey(), value);
        }
        return Optional.of(new Choice(choice.runbook(), choice.action(), inputs));
    }

    private static String digest(String content) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(content.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }
}
