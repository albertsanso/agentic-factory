# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- A work item has one repository, one requester and the workflow version of its project, for good. `RequirementWorkStarter` already creates work items from something larger, with IDs made from names, so that a repeat creates nothing.
- The shipped workflows for changes begin with `specify`, whose gate only the requester decides. `Trigger.Started` always leads to the first stage.
- A specification is an artifact of a run. `StageResults.specifications` of agent execution is its only source: instructions of later runs, plans, coverage, gates, pull requests, releases and provenance read it there.
- The control plane never reads a repository itself. `ScanCheck` of quality starts a sandbox of the scanner image, without network, and runs `asf-scan`, which looks only at what a change touched.
- OSV-Scanner has offline data for Maven and npm. `BuildFiles` reads `pom.xml` and `package-lock.json`, and names the build files that it cannot read.
- There is no team in the factory. What comes closest is a project.
- Nothing waits inside a workflow, and slow work runs outside workflows and transactions.

## Goals / Non-Goals

**Goals:**

- No stage, check or approval of a project is weakened by a campaign.
- What starts and stops is decided by code, from stored states, and can be repeated.
- Work items of a campaign behave like any other: retry, answer, cancel, feedback, budgets, figures.

**Non-Goals:**

- Codemods. The Coder makes the change; a recipe can be named in the instructions if the image of the repository has the tool.
- More than two waves. The limits do the rest.
- Changing the brief of a started campaign. End it and start another: its search no longer finds what was merged.
- Finding transitive Maven dependencies, which needs a resolved build.
- Campaigns by requesters, or from an advisory without a person.
- Messages in Slack. A stopped campaign shows on the overview.

## Decisions

### 1. A campaign is an aggregate of work management

```
 Campaign -- brief, search criterion, limits, revision
    |
    +-- CampaignRepository (one per configured repository)
          search:  WAITING -> FOUND | NOT_FOUND | UNKNOWN(reason)
          target:  chosen? pilot? added by a person? left out?
          work  :  WorkItemId, once started --> WorkItem (campaign, fromBrief)

 PREPARING --start--> RUNNING --every target ended--> DONE
                       |   ^
        limit, budget, |   | resume (person, reason)
        or a person    v   |
                      STOPPED          PREPARING, RUNNING, STOPPED --end--> ENDED
```

*Pilot* and *rollout* are not stored: the pilot is over when each of its targets is `DONE`, `CANCELLED` or `BLOCKED`. The state of a target is read from its work item, never copied. `CampaignProgress` (pure) computes all of it: states, failure rate, what may start, whether to stop or end.

Creating work items and the state of the campaign is one transaction, as both are in the schema `work_management` (`V24` adds two nullable columns to `work_item`, `V25` the tables `campaign`, `campaign_criterion` and `campaign_repository`).

*Alternatives:* a DBOS workflow per campaign, as the stub said, which would wait for weeks; an epic with a requirement per repository, which belongs to one project and would need a requirement written in each.

### 2. A sweep moves campaigns

`CampaignSweep` of the control plane pushes `AdvanceCampaignsCommand` every 15 seconds. The handler takes one advisory transaction lock for all campaigns, since the limit of a project counts the work of all of them, and for each running campaign:

1. ends it if every target has ended,
2. stops it if failures or cost exceed the limits,
3. starts targets, those of the pilot first and the others only after it, by name, while the limits leave room.

Start, stop, resume, end and leaving out take the same lock. The ID of a work item is made from campaign and repository.

*Alternative:* subscriptions to `WorkItemDone`, `WorkItemBlocked` and `WorkItemCancelled`. They would only save seconds, and a repository that can be delivered again has no event.

### 3. The brief stands for a specification, at its only source

`WorkItem` gets a link to its campaign and the flag `fromBrief`, set when it is created and never changed.

- The workflow `started` reads the flag in a step and passes it in `Trigger.Started`. The interpreter then starts the stage after the first one, if the first one specifies (`CompiledWorkflow.specifies()`). This changes the steps, so `dbos.application.version` goes up.
- `WorkItemApi.brief(id)` gives title, instructions, criteria, digest, and who approved it and when. `Specifications` of agent execution answers with it as version 1 for a work item with `fromBrief`. So instructions, `PlanRules`, coverage, gates, pull requests, releases and provenance get it without knowing campaigns.
- This version has no run and no stage, so that every stage is told that it is approved. `Specification.runId` and `stage` become nullable, and those who read it are changed: `StageResultsAdapter`, `OpenGateCommandHandler`, `FindWorkItemSpecificationsQueryHandler` (which takes approver and time from the brief), provenance and the portal.

The rule that a gate is about a specification only if its run stored one stays: the brief has no gate, as its approval is the start of the campaign. If feedback returns work to `specify`, because a definition names no `feedback-to`, the Analyst writes version 2 and the requester approves it as usual.

*Alternatives:* a workflow for campaigns without `specify`, which would replace the stages and gates that a project chose; an artifact without a run in the store, which every reader of artifacts would have to know.

### 4. Which projects still specify

`fromBrief` is false if the risk class of the project demands a specification (`PolicyDemands`) or the gate of the first stage needs a signature, read when the work item is created. Then the Analyst gets the brief as the intent, and the check that a specification keeps the criteria of a requirement (`FinishRunCommandHandler`) also covers those of the brief. The page of the campaign computes the same before the start (`BriefRule`, one place).

A workflow without a specification stage starts at its first stage, as always, and its agents get the brief all the same.

### 5. The operator who starts is the requester

They approved the brief, answer the questions of agents, and can approve no change of the campaign. Access needs no rule of its own, because operators see every project. Anybody else who creates campaigns would learn which repositories exist.

The intent has the channel `campaign`. Its text (`IntentText`) holds title, instructions, criteria with their IDs, and what the search found in this repository, each fenced. IDs are given by the factory (`C1`, `C2`, ...). `urgentReason` comes from the campaign if the project requires iterations. `OpenWorkListJdbc` compares title and instructions of the campaign, not the text around them.

### 6. Search is a mode of the scanner

`asf-scan find <criterion>` reads the whole checkout and writes a document of its own form (`asf-find/1`), so `Document` does not change:

| Criterion | How | Affected if |
| --- | --- | --- |
| `advisory`: CVE or GHSA ID | OSV-Scanner on all build files that it is given today, IDs and aliases | a package has it |
| `dependency`: ecosystem, name, optional target version | `BuildFiles` | it occurs in another version than the target, or in an unknown one |
| `text`: fixed text, optional path patterns | `git grep -F` on the checkout | a tracked file has it |

Versions are compared for equality alone: an order would have to be right for each ecosystem. A match is a path with package and version, at most 50 for each repository, never a line of a file. The criterion is one JSON argument, never part of a shell command, and a text is no pattern, so it cannot be made slow.

A repository without a match is `UNKNOWN` if it has build files that cannot be read, for the two criteria about dependencies. An advisory that the data does not know finds nothing, so the answer names the date of the data, and the page says that a newer advisory needs a newer image. An older scanner image ends with code 2: the reason then says to build it again.

`RepositorySearch` in `asf-quality-api` runs one search and returns, next to `ScanCheck` and with its cleanup of sandboxes. Work management claims a repository with a lease (at most 3 attempts), calls it outside a transaction and stores the answer; `CampaignSearchSweep` does this on 2 threads of its own. Changing the criterion starts all searches again, and an answer names the revision of the criterion that it is for.

*Alternatives:* an index of all code, which is another thing to operate and keep fresh; reading files through GitHub, which has no vulnerability data and gives the repository to a parser in the control plane.

### 7. What counts as a failure

A target that is `BLOCKED` or `CANCELLED` has failed. Once the pilot is over, the campaign stops when

```
failed and not excused / ended or blocked  >  limit
```

The same formula holds after the pilot, over all targets that started. Resuming excuses the failures of that moment: they stay in the denominator. A blocked target that somebody answers is in progress again and counts no more, so the rate can fall; a stopped campaign still waits for a person.

*Alternative:* counting only cancelled work. A pilot in which every repository is blocked would then never end nor stop.

### 8. Limits

| Limit | Default | Counts |
| --- | --- | --- |
| `max-open-per-project` | 3 | open work of all campaigns in the project |
| `max-open` | 10 | open work of this campaign |
| `max-failed` | 30 % | see 7 |
| budget | none | `RunCosts.ofWorkItems` of its work items |

Open is every started work item that has not ended, except one that is `BLOCKED` and has no open pull request (`ChangeDeliveryApi`): it would otherwise hold up its project until somebody has time. If it goes on later, the limit can be exceeded by it. Work counts from its start and not from its pull request, or a project would get all of them at once. The default project counts as one project.

The limit of a project is that of the campaign that wants to start work. A setting of the project would be better placed, and can come later as an upper bound.

### 9. API and access

`GET /campaigns`, `GET /campaigns/{id}` for operators and auditors; `POST /campaigns`, `PUT /campaigns/{id}`, `PUT /campaigns/{id}/targets`, and `POST /campaigns/{id}/{search,start,stop,resume,end,leave-out}` for operators. Whatever changes a campaign names the revision that the person saw, and is refused with 409 for another one. Each path gets a rule in `SecurityConfiguration` and an entry in `SeparationTest`.

A work item shows `campaign` with ID and title. The link in the portal is only for those who may read campaigns.

`CampaignStarted`, `CampaignStopped`, `CampaignResumed`, `CampaignEnded` and `CampaignRepositoryLeftOut` are events for the journal alone. No workflow starts from them.

## Risks / Trade-offs

- [A bad brief is multiplied, as nobody approves a specification per repository] → the pilot, the failure limit, all later stages and gates, and people who merge.
- [The search misses transitive Maven dependencies and new advisories] → the page says what was searched and with data of which day; repositories can be added by hand.
- [One pull request that nobody merges holds the pilot for ever] → the page names it first. A person can cancel that work, which counts as a failure, or resume after it stopped.
- [`Specification.runId` and `stage` become nullable] → it is changed in the first group that needs it, with a test for each reader. `DeliveryWorkflow` reads it inside steps and stores none.
- [A campaign fills the queue of runs, which is first come, first served] → `max-open`, 10 by default, and operators can lower it before the start.
- [The operator who starts cannot sign, and a project wants signed specifications] → the page marks these repositories before the start; the specification waits for a password, as for other work.
- [Many clones at once] → 2 searches at a time.

## Migration Plan

The migrations only add tables and nullable columns, so the previous release runs on the new schema. Build the scanner image again (`deploy/build.sh`); until then, searches end as not known and repositories can be chosen by hand. The new `dbos.application.version` follows the usual upgrade, which lets open transitions finish first. Going back is possible while no campaign has started: the previous release would send work with `fromBrief` whose start is still pending to the Analyst, which is safe but asks for a specification.

## Run on GitHub (task 6.5, 2026-12-31)

One campaign for `org.apache.commons:commons-text`, to 1.10.0, over two test repositories on GitHub that named 1.9 in their `pom.xml`, one of them private. The five processes ran by hand with real Claude, the scanner image of this change and a database of their own.

- The search found the file and version in both repositories.
- The second repository had no work item while the pull request of the pilot was open. It started seconds after the factory saw the merge, which took up to the poll interval of 2 minutes.
- Both pull requests changed the version line and nothing else. No specification was written, each had one gate (tier 2) for an approver other than the starter, the provenance named the campaign with nothing missing, and the campaign ended as done.
- In the second repository, which has shell tests, the Tester added one, the Reviewer refused it as against "change nothing else", and the Coder removed it: one rework round that instructions of this kind can cause.
- Model cost: 0.87 USD, 0.22 for the pilot and 0.65 with the rework round.
- The private repository was cloned with the Git credentials of the machine. This is not specific to campaigns, and a deployment in containers has none.

Nothing differed from the decisions above. Not tried here: a search by advisory or text, a blocked or stopped campaign (covered by `CampaignIT`), and the Compose deployment.
