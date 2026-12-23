# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- An agent can already end as `blocked` with a reason; a person answers, and every later run gets reason and answer. A gate can already return work to its own stage, with the comment.
- `WorkflowInterpreter` opens a gate if a role is required at the tier of the change. Without a change the tier is 0, unless the agent raised it.
- A gate is about the digest of the collected change. Without one it is the digest of an empty patch, the same for every work item.
- `Gate.decidableBy` refuses the requester first, before it looks at roles.
- Feedback of the pull request goes to `stages().getFirst()`, in the interpreter and in `feedbackReceived` when the rounds are used up.
- Reports reach later runs, gates and pull requests by a fixed list of artifact types (`ArtifactNames`). An artifact of another type is stored, but nobody reads it.
- Intents follow one workflow, the highest version of the one in `ASF_WORKFLOW`. New versions of an agent need a release by a person; the first version of a new role is released by itself.
- `add-web-portal` changes the requirements about gates too and must be archived first.

## Goals / Non-Goals

**Goals:**

- The exception to the separation of duties rests on what a run produced, not on what a file says.
- No new step in a durable workflow, so `dbos.application.version` stays.
- Coder, Reviewer and Security agent use the specification without a new version.

**Non-Goals:**

- A person editing a specification by hand. They comment, and the Analyst writes.
- Proving that a test covers a criterion. The Tester claims it, and people see it as a claim.
- Letting an intent choose its workflow.

## Decisions

### 1. The shipped process

```yaml
workflow: simple
version: 2.0.0
feedback-to: implement
stages:
  - id: specify
    agent: analyst
    gate:
      return-to: specify
      approvers: { requester: 0 }
  - id: implement
    agent: coder
  # test, review and security as in 1.2.0
```

```
intent --> specify --> requester --> implement --> test --> review --> security --> gate --> pull request
            ^   |          |             ^                                                        |
            |   +-blocked--+--comment    +------------- failed checks, reviews, conflicts --------+
            +-- answer ----+
```

Tier 0 is required at every tier, so the gate always opens and the interpreter needs no new rule. It is version 2.0.0 because everybody who submits an intent now has something to do.

*Alternative:* open the gate from tier 2, as the technical overview says. Before there is code, the tier is only the claim of the Analyst, and one that misreads an intent also misjudges its risk.

### 2. The specification is an artifact type of its own

`specification@1.0.0` in `config/artifact-types`:

| Field | Content |
| --- | --- |
| `summary` | What will be different, in the words of the requester's domain |
| `criteria` | `[{id, text}]`, at least one; IDs such as `AC-1` |
| `assumptions` | What the Analyst decided without asking |
| `outOfScope` | What the requester might expect and will not get |
| `designNotes` | Markdown for larger changes, or empty |

The output format of the model cannot limit lengths, so the number of criteria, blank texts and repeated IDs are checked where `findingsProblem` is. A run that breaks these rules fails and stores nothing.

`StageResults` gets `specifications(workItemId)`: every version with number, run, time, SHA-256 and content. The version number is the position among the specifications of the work item; it is not the version of the type.

*Alternative:* `report@4.0.0` with criteria. It would reach later runs with today's code, but among the claims of agents and with every rejected version, and nothing could tell what was approved.

### 3. A gate knows its subject

`Gate` gets a `subject`: `CHANGE` or `SPECIFICATION`. `OpenGateCommandHandler` derives it: if the run of the gate stored a specification, that is the subject and its SHA-256 the digest; otherwise it is the change, as today. `GateApi.open` keeps its signature.

| | `CHANGE` | `SPECIFICATION` |
| --- | --- | --- |
| Requester | refused first, as today | the only one who may decide, for the role `requester` |
| Commits of people | their authors are refused | not looked at |
| Evidence | as today, with the coverage of the criteria | the version number, assumptions as needing attention |

A definition that puts `requester` on a code gate is refused at startup. If one got through, its gate would have the subject `CHANGE`, and nobody could approve it. The work item can be cancelled. That is the safe side to fail on.

`Decidability` gets the refusal `ONLY_REQUESTER`. The answer about a gate gets `subject`; `change` stays the name of the digest, so clients that decide need no change. `governance.gate` gets a column `subject`, `CHANGE` for existing rows.

*Alternative:* a setting that switches the separation of duties off for a gate. The spec forbids it, and one wrong line would let people approve their own code.

### 4. What the control plane checks at startup

For the first stage, all versions of the role must agree: they produce `specification` and have `changes: discard`, or none does. A stage with such a role must be the first, and its gate must have `requester: 0` as its only approver. `requester` anywhere else is refused, and so is the approver role `requester` in `ASF_USERS_FILE`. The warning about roles that nobody has leaves it out.

The check needs the agent versions, so it stands with the one for the workflow for tests; what a definition alone can show is checked in `WorkflowDefinition`.

### 5. The specification travels in the instructions

`requestRun` composes the text of a run from the intent and what people said. It now also reads the latest specification:

- For a later stage: "The requester approved this specification. Where it and the text above differ, it wins", with summary, criteria with their IDs, assumptions, what is out of scope and design notes.
- For the specification stage itself: "This is your last version", so that a comment has something to refer to.

The latest version is the approved one whenever a later stage runs: only the first stage writes one, and its gate comes before anything else. The read is inside the existing step `requestRun`.

The text is fenced like the description of a pull request, since an agent wrote it. It becomes part of the task, which survives the shortening of a conversation and lets the context pack find the modules that the specification names.

*Alternative:* the history of reports, which the prompts tell agents to treat as claims to check.

### 6. Where feedback returns

`feedback-to` is an optional setting of the definition. `CompiledWorkflow` answers `feedbackStage()`, the first stage if there is none, and both places that use `getFirst()` for feedback use it. The column in `project_workflow` is empty for existing definitions, which therefore stay equal to their files.

An approver of the code gate can only return to the stage of that gate, `implement`. If the specification itself is wrong at that point, the work is cancelled and submitted again. An installation that wants more sets `return-to: specify`, which then asks the requester again.

### 7. Coverage of the criteria

`report@4.0.0` is `report@1.0.0` with `criteria: [{id, covered, tests, reason}]`. `tester@1.3.0` produces it and is told to name, for each criterion of the specification, the tests that it ran and saw pass.

`CriteriaCoverage` in agent execution joins the approved specification with the latest such report. Each criterion is *covered*, *not covered* or *not reported*; unknown IDs are dropped. Gate, pull request, API and portal all use this answer. It holds nothing: [portal-screens.md](../../../../docs/requirements/portal-screens.md) decided that a merge can be approved with an open criterion.

The reader of report text adds the criteria, so that later agents see them too.

*Alternative:* an exit criterion that requires every criterion to be covered. It would rest on the claim of an agent, and push the Tester to claim coverage.

### 8. The Analyst

`analyst@1.0.0` has `read_file` and `run_command`, `changes: discard`, a context pack and `specification@1.0.0`. Its prompt says:

- Read the code before asking; do not ask what the repository answers.
- Ask when two readings lead to different results for the requester. Put all questions in one answer, numbered, with a suggestion for each, and end as `blocked`.
- Otherwise decide, and list it as an assumption.
- Criteria describe behaviour that a test can show, not how to write the code. Keep the IDs of criteria that stay the same.
- `defects` is no outcome for this stage.
- Raise the risk tier as other agents do. The claim stays and counts at the gate about the code.

The worker's general rules ask for a summary of one or two sentences. They get an exception for questions, so that a list is not squeezed.

### 9. Reading it

`GET /work-items/{id}/specifications` in `asf-governance-rest-api`, for everybody who may read the work item: every version with its content, `approvedBy` and `approvedAt` or null, and for the approved one the coverage. Governance answers, as it knows the decisions and already reads `StageResults`. Decisions are matched by run and not by digest, as two versions can have the same text.

`PullRequestDescription` gets a section `Specification`. The provenance lists the artifact with its run (`FindRunHistoryQueryHandler`). The journal needs nothing new: the decision about the gate is already an entry.

In the portal, the page of a gate shows the specification in place of the difference if the subject is `SPECIFICATION`, and the page of a work item gets a card for it. Criteria of two versions are compared by ID.

## Risks / Trade-offs

- [Every intent waits for a person, also a small one] → Deliberate. The gate is one short page; an installation can keep `simple@1.2.0`. If it becomes a burden, let an intent choose its workflow.
- [Requesters approve without reading] → Assumptions are marked as needing attention, and the page shows their own words next to the specification. The code gate still needs another person.
- [The requester left or is a script] → The work waits until it is cancelled. The README says that whoever submits must approve.
- [The Analyst asks too much or too little] → A suite of golden tasks for the role can measure it later; `evaluate-agents` grades changes with a test, which does not fit a specification yet.
- [`tester@1.2.0` stays released after an upgrade] → Criteria are shown as not reported, never as covered. The upgrade notes name the release as a step.
- [A specification steers later agents, and its text comes from an agent] → It is fenced, a person approved it, and tools and gates apply as to any run.

## Migration Plan

1. Archive `add-web-portal` first.
2. Deploy with the new `config/artifact-types`, `config/agents` and `config/workflows`. The first start adds the two columns, publishes the types, the agents and `simple@2.0.0`, and releases `analyst@1.0.0`.
3. Release `tester@1.3.0`, with a reason, as the role has no suite.
4. An installation that does not want the gate leaves `simple-2.0.0.yaml` out.

To go back, first let work on `simple@2.0.0` end or cancel it, as the old release does not know its settings. Then remove the file, the Analyst and `tester@1.3.0`, release `tester@1.2.0`, and deploy the old release. The columns can stay.
