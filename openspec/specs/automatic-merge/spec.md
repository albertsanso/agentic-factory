# automatic-merge Specification

## Purpose

Frees reviewers from routine changes while limiting what can go wrong.

## Requirements

### Requirement: Only low-risk changes merge alone

The system SHALL merge without a person only changes of the tiers that the project allows, never above tier 1, whatever a policy or a project says. It SHALL judge the tier and the required approvals at the moment of the merge, by the active policy and the settings that the project has then, and SHALL NOT use a lower tier than the one assessed before.

#### Scenario: Allowed tier

- **WHEN** a project allows tier 0, and the pull request of a change that touches only documentation meets every condition
- **THEN** the factory merges it, and the work item is done

#### Scenario: Tier rises

- **WHEN** a change reaches tier 2 after an update
- **THEN** it waits for a person

#### Scenario: Another policy since the assessment

- **WHEN** a change was assessed as tier 1, and the policy version that was activated since gives it tier 2
- **THEN** it waits for a person

#### Scenario: Approval missing

- **WHEN** the project requires an approval from tier 1 on since the change of tier 1 was delivered, and nobody gave it for this change
- **THEN** it waits for a person

#### Scenario: Project does not allow it

- **WHEN** the work belongs to the default project, or to one that does not allow automatic merging
- **THEN** it waits for a person

### Requirement: Only verified changes merge alone

The system SHALL merge without a person only a change that every verification of its workflow passed, that has no open finding of medium or high severity, and whose workflow version checks for secrets, unsafe code, dependencies and weakened tests. For tier 1 the workflow version SHALL also have a stage after the last one that changes anything, whose agent judges the change and cannot alter it. A finding that a person accepted SHALL NOT hold the merge.

#### Scenario: Finding of medium severity

- **WHEN** the verification passed with an open finding of medium severity
- **THEN** the change waits for a person, and the reason names the number of findings

#### Scenario: Accepted finding

- **WHEN** a person accepted the only open finding as a false positive
- **THEN** the finding does not hold the merge

#### Scenario: Workflow without checks

- **WHEN** the work item follows a workflow version that lacks one of the four checks
- **THEN** it waits for a person, and the reason names the check

#### Scenario: No independent review

- **WHEN** a change of tier 1 follows a version without a stage that only judges
- **THEN** it waits for a person

### Requirement: All named checks must have passed

The system SHALL merge without a person only in a repository whose settings name the checks that count, and only when each of them exists for the head of the branch and succeeded. A check that is missing, was skipped or cancelled, or passed only when the factory repeated it SHALL NOT count as passed.

#### Scenario: Check has not appeared yet

- **WHEN** two checks are named, and only one of them exists and has passed
- **THEN** the pull request is not merged, and is looked at again

#### Scenario: Flaky check

- **WHEN** a named check failed and passed when it was repeated
- **THEN** the pull request waits for a person

#### Scenario: No checks named

- **WHEN** the repository names no checks
- **THEN** nothing in it is merged without a person, and the page of the project says so

### Requirement: People who take part decide

The system SHALL leave the merge to people when a person committed to the branch, or wrote a review of the pull request that is not an approval, in any earlier round too, and while the pull request is a draft or its work item is paused.

#### Scenario: Plain comment in a review

- **WHEN** a person submits a review that only comments, before the merge
- **THEN** the pull request waits for a person

#### Scenario: Changes requested and made

- **WHEN** a person requested changes, and the agents made them
- **THEN** the updated pull request waits for a person

#### Scenario: Branch updated by a person

- **WHEN** a person merges the base branch into the branch
- **THEN** the pull request waits for a person, as its head is not the commit that the factory verified

#### Scenario: Draft

- **WHEN** a person turns the pull request into a draft, and later back
- **THEN** it is not merged while it is a draft, and can be merged afterwards

#### Scenario: Approval

- **WHEN** a person approves the pull request and does nothing else
- **THEN** the approval does not hold the merge

### Requirement: The merge is of the verified commit

The system SHALL ask the platform to merge only at the commit that holds exactly the delivered change, and SHALL merge nothing if the branch has moved. It SHALL leave it to the platform to refuse a merge, SHALL never work around a refusal, and SHALL NOT merge twice when a step is repeated.

#### Scenario: Push at the last moment

- **WHEN** a person pushes between the look at the pull request and the merge
- **THEN** the platform refuses the merge, and the pull request waits for a person

#### Scenario: Protected branch

- **WHEN** the rules of the base branch do not let the factory merge
- **THEN** the pull request stays open and waits for a person, with the reason of the platform, and the work item is not blocked

#### Scenario: Answer lost

- **WHEN** the platform merged, and the control plane stopped before it recorded that
- **THEN** the next look records the merge once, as one by the factory

#### Scenario: Person was faster

- **WHEN** a person merges the pull request just before the factory does
- **THEN** the merge is recorded with that person, and not as automatic

### Requirement: Automatic merging can be stopped

The system SHALL stop all automatic merging within one minute when an authorised person asks for it: an operator or a person with the approver role `security`. Only an operator who also has that role SHALL lift the stop, with a reason. The stop SHALL hold across restarts and for every replica, and SHALL NOT keep people from merging. If the state of the stop cannot be read, nothing SHALL be merged.

#### Scenario: Emergency stop

- **WHEN** the stop is activated
- **THEN** no further change is merged without a person until it is lifted

#### Scenario: Merge in progress

- **WHEN** the stop is activated while the platform is carrying out a merge
- **THEN** that merge may still complete within the minute, and no other one starts

#### Scenario: Restart

- **WHEN** the control plane restarts while the stop is active
- **THEN** it is still active

#### Scenario: Lifted without the role

- **WHEN** an operator without the approver role `security` lifts the stop
- **THEN** it is refused, and the stop stays

#### Scenario: Stopped twice

- **WHEN** a second person activates a stop that is active already
- **THEN** it stays as it is, with the name of the first

### Requirement: It is visible why a pull request waits

The system SHALL show for each open pull request whether the factory may merge it, and if not, every reason that it found at the last look. It SHALL say in the description of a pull request that the factory may merge it, and how a person can prevent that, when the project allows the tier of the change at that moment.

#### Scenario: Several reasons

- **WHEN** a pull request has an open finding, and a person wrote a review
- **THEN** both reasons are shown

#### Scenario: Waiting for checks

- **WHEN** nothing holds the merge but a check that still runs
- **THEN** the pull request is shown as waiting for that check, and not as waiting for a person

#### Scenario: Description

- **WHEN** a pull request of tier 0 opens in a project that allows tier 0
- **THEN** its description says that the factory merges it without a person once its checks pass, unless somebody reviews it with a comment, pushes to it or makes it a draft

### Requirement: Merged changes are sampled

The system SHALL select a configured share of the merged changes for review by a person. It SHALL draw at random when it records the merge, once for each merge, so that neither the draw nor a repetition of it can be foreseen or influenced by agents. The share SHALL be from 1 to 100 per cent, and 100 unless the project says otherwise. Merges by people SHALL NOT be drawn.

#### Scenario: All merges

- **WHEN** a project keeps the share of 100 per cent, and the factory merges a change
- **THEN** the change waits for its review

#### Scenario: Merge recorded twice

- **WHEN** the event of a merge is delivered again
- **THEN** the change is not drawn a second time

### Requirement: People review the samples

The system SHALL let a person with the approver role `code-owner` in the project decide once about a drawn change, as it was merged: no defect, or a defect with a description. The requester of the work SHALL NOT decide. The decision SHALL be final and change nothing in the repository.

#### Scenario: Defect in a sample

- **WHEN** the review finds a defect
- **THEN** the defect counts against the agent version that wrote the change

#### Scenario: No defect

- **WHEN** the review finds no defect
- **THEN** the change counts as accepted without changes

#### Scenario: Requester

- **WHEN** the requester of the work has the role `code-owner` and decides about its sample
- **THEN** it is refused

#### Scenario: Two people at once

- **WHEN** two people decide about the same sample
- **THEN** the first decision counts, and the second one is refused and shows it

#### Scenario: Project of others

- **WHEN** a person without access to the project asks for the review
- **THEN** the answer is that for work that does not exist

### Requirement: Unreviewed samples hold further merges

The system SHALL merge nothing more without a person in a project while a configured number of its samples, by default ten, waits for review.

#### Scenario: Nobody reviews

- **WHEN** ten samples of a project wait, and another change meets every other condition
- **THEN** it waits, and the reason names the reviews that are open

#### Scenario: Reviewed again

- **WHEN** one of the ten is reviewed
- **THEN** the change is merged at the next look, if it still meets every condition
