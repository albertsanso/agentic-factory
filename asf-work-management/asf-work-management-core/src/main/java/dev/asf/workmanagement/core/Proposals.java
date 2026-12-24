package dev.asf.workmanagement.core;

import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.RunApi;
import dev.asf.agentexecution.api.ScopeProposal;
import dev.asf.agentexecution.api.StageResults;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.Iteration;
import dev.asf.workmanagement.core.domain.model.IterationStatus;
import dev.asf.workmanagement.core.domain.model.Judgment;
import dev.asf.workmanagement.core.domain.model.Proposal;
import dev.asf.workmanagement.core.domain.model.ProposalCandidate;
import dev.asf.workmanagement.core.domain.model.Requirement;
import dev.asf.workmanagement.core.domain.model.Slice;
import dev.asf.workmanagement.core.domain.port.IterationRepository;
import dev.asf.workmanagement.core.domain.port.RequirementRepository;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/** Asks an agent to propose a scope, and applies what it says, in the transaction of the caller. */
public class Proposals {

    /** The agent role that proposes, and the stage under which its run and what it writes are stored. */
    public static final String ROLE = "iteration-planner";

    private static final String STAGE = "plan-iteration";

    /** What an agent judges at once. */
    static final int MAX_CANDIDATES = 40;

    private final IterationRepository iterations;
    private final RequirementRepository requirements;
    private final RunApi runs;
    private final StageResults results;
    private final Clock clock;

    public Proposals(
            IterationRepository iterations,
            RequirementRepository requirements,
            RunApi runs,
            StageResults results,
            Clock clock) {
        this.iterations = iterations;
        this.requirements = requirements;
        this.runs = runs;
        this.results = results;
        this.clock = clock;
    }

    public void request(Iteration iteration, Backlog backlog, String person) {
        if (iteration.status() != IterationStatus.PLANNED) {
            throw PlanningRefusedException.conflict(
                    "Only a plan that is not submitted can be proposed by an agent", null);
        }
        if (iteration.goal().isEmpty()) {
            throw PlanningRefusedException.conflict("Write the goal of the iteration first", "goal");
        }
        var all = candidates(iteration, backlog);
        if (all.isEmpty()) {
            throw PlanningRefusedException.conflict(
                    "There is nothing to propose: no requirement has a priority, a repository and an open criterion, "
                            + "besides those that people chose or took out",
                    null);
        }
        var candidates = all.stream().limit(MAX_CANDIDATES).toList();
        var proposal = Proposal.request(
                new WorkItemId(UUID.randomUUID()),
                iteration,
                candidates,
                all.stream().skip(MAX_CANDIDATES).map(ProposalCandidate::requirement).toList(),
                person,
                clock.instant());
        iterations.save(proposal);
        try {
            runs.requestProposal(
                    new RunId(proposal.id().value()),
                    new AgentTask(
                            proposal.id(), STAGE, ROLE, "", ProposalText.of(iteration, backlog, candidates)));
        } catch (IllegalStateException e) {
            // Such as a factory whose configuration lacks the agent. Planning works without it.
            throw PlanningRefusedException.conflict(e.getMessage(), null);
        }
    }

    /**
     * Those that can be chosen, and those of people that nobody has split: the agent splits them, and whether they serve
     * the goal is decided.
     */
    private static List<ProposalCandidate> candidates(Iteration iteration, Backlog backlog) {
        var toSplit = iteration.commitments().stream()
                .filter(commitment -> commitment.chosenBy() != null && !commitment.carriedOver())
                .map(commitment -> backlog.find(commitment.requirement()).orElseThrow())
                .filter(requirement -> requirement.latest().split() == null
                        && iteration.commitment(requirement.number()).orElseThrow().version()
                                == requirement.latest().number());
        var wanted = Stream.concat(toSplit, ScopeSelection.candidates(iteration, backlog).stream())
                .map(Requirement::number)
                .toList();
        return backlog.ordered().stream()
                .filter(requirement -> wanted.contains(requirement.number()) && ScopeSelection.ready(requirement))
                .map(requirement -> new ProposalCandidate(
                        requirement.number(),
                        requirement.latest().number(),
                        requirement.latest().criterionIds(),
                        backlog.works(requirement.number()).open(),
                        requirement.latest().split() != null))
                .toList();
    }

    /** {@code failure} is null if the run succeeded. */
    public void end(Proposal proposal, Backlog backlog, String failure) {
        var iteration = iterations.findIteration(proposal.project(), proposal.iteration()).orElseThrow();
        var written = failure == null ? results.scopeProposal(proposal.id()) : Optional.<ScopeProposal>empty();
        if (failure != null) {
            proposal.fail(failure);
        } else if (written.isEmpty()) {
            proposal.fail("The agent left no proposal");
        } else if (iteration.status() != IterationStatus.PLANNED) {
            proposal.discard("The scope was submitted or started before the agent had finished");
        } else {
            apply(proposal, iteration, backlog, written.get());
        }
        iterations.save(proposal);
    }

    private void apply(Proposal proposal, Iteration iteration, Backlog backlog, ScopeProposal written) {
        for (var judged : written.requirements()) {
            candidate(proposal, judged.requirement())
                    .filter(_ -> judged.servesGoal() && !judged.workItems().isEmpty())
                    .ifPresent(candidate -> split(backlog, candidate, judged));
        }
        var judgments = written.requirements().stream()
                .filter(judged -> candidate(proposal, judged.requirement()).isPresent())
                .map(judged -> new Judgment(judged.requirement(), judged.servesGoal(), judged.reason()))
                .toList();
        var selection = ScopeSelection.select(iteration, backlog, judgments);
        iteration.propose(selection.commitments());
        iterations.save(iteration);
        proposal.apply(judgments, selection.deferrals());
    }

    private static Optional<ProposalCandidate> candidate(Proposal proposal, int requirement) {
        return proposal.candidates().stream()
                .filter(candidate -> candidate.requirement() == requirement)
                .findFirst();
    }

    /** Only where nobody has split it, written another version or started it in the meantime. */
    private void split(Backlog backlog, ProposalCandidate candidate, ScopeProposal.Judged judged) {
        var requirement = backlog.find(candidate.requirement()).orElseThrow();
        var works = backlog.works(candidate.requirement());
        if (requirement.latest().number() != candidate.version()
                || requirement.latest().split() != null
                || works.hasWork(candidate.version())
                || requirement.inForce() != null) {
            return;
        }
        requirement.splitByAgent(
                judged.workItems().stream()
                        .map(item -> new Slice(
                                item.id(), item.title(), item.description(), item.criteria(), item.dependsOn()))
                        .toList(),
                works.open());
        requirements.save(requirement);
    }
}
