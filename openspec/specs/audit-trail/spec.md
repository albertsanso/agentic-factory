# audit-trail Specification

## Purpose

Makes every change explainable afterwards to reviewers and compliance officers.

## Requirements

### Requirement: Changes are traceable to their intent

The system SHALL return, for a work item, its intent and requester, its runs with their agent versions and models, their model and tool calls, their reports and changes, the risk with its policy version, the approvals, what people did to it, and its pull request with the merge. It SHALL NOT return the content of conversations or tool calls.

#### Scenario: Audit request

- **WHEN** an auditor asks for the provenance of a work item whose pull request was merged
- **THEN** the chain from the intent to the merge commit is returned, with the name of each person who submitted, acted, approved or merged

#### Scenario: Work in progress

- **WHEN** an auditor asks for the provenance of a work item that has not ended
- **THEN** what exists so far is returned, and links that are not due yet are not called missing

#### Scenario: Unknown work item

- **WHEN** an auditor asks for a work item that does not exist
- **THEN** the answer says that it is unknown

### Requirement: Provenance can be found by commit

The system SHALL return the provenance of the work item that a commit belongs to, for the merge commit of its pull request and for every commit that the factory pushed for it.

#### Scenario: Merge commit

- **WHEN** an auditor asks with the merge commit of a pull request, also if its commits were squashed
- **THEN** the provenance of its work item is returned

#### Scenario: Commit of a rework round

- **WHEN** an auditor asks with a commit that the factory added to the branch in a later round
- **THEN** the provenance of the same work item is returned

#### Scenario: Commit that the factory does not know

- **WHEN** an auditor asks with a commit that the factory neither pushed nor saw as a merge commit
- **THEN** the answer says that the commit is unknown, and names no work item

### Requirement: Missing links are named

The system SHALL name each link of the chain that should exist and does not, with the reason if it is known.

#### Scenario: Work from before the audit trail

- **WHEN** an auditor asks for a work item that started before the system kept a journal
- **THEN** what other records hold is returned, and the answer says that people's actions and hashes from before are not recorded

#### Scenario: Merger unknown

- **WHEN** the platform did not say who merged the pull request
- **THEN** the merge is returned, and the person is named as missing

#### Scenario: Nothing to approve

- **WHEN** a change needed no approval because of its tier
- **THEN** the answer says that none was needed, and names no missing link

### Requirement: Actions of people are recorded with their name

The system SHALL record who submitted an intent, requested a review or a diagnosis, answered, retried, cancelled, paused or resumed a work item, changed a budget, decided a gate, replayed an event, activated a policy version, set up or changed a project, published, approved or declined an agent version, or merged a pull request, and when. It SHALL take the name from the authenticated identity, and for a merge from the platform. It SHALL record only actions that took effect.

#### Scenario: Work cancelled

- **WHEN** a requester cancels the work item of somebody else
- **THEN** the journal holds the action with the name of the one who cancelled

#### Scenario: Budget raised

- **WHEN** an operator changes the budget of a work item
- **THEN** the journal holds the new amounts and the name of the operator

#### Scenario: Refused action

- **WHEN** a person tries to resume a work item that is not paused
- **THEN** the journal holds no such action

#### Scenario: Review requested

- **WHEN** a requester asks for the review of a pull request
- **THEN** the journal holds the request with their name, the repository and the number of the pull request

#### Scenario: Policy activated

- **WHEN** a security approver activates a policy version
- **THEN** the journal holds the version, the one before and their name, and not the reason

#### Scenario: Project changed

- **WHEN** an operator changes the risk class or the approvers of a project
- **THEN** the journal holds the project, each changed setting with its old and new value, and the name of the operator

#### Scenario: Agent version published

- **WHEN** an operator publishes an agent version in the portal
- **THEN** the journal holds the role, the version, the one it is based on, the names of the changed settings and their name, and neither the prompt nor the reason

#### Scenario: Diagnosis requested

- **WHEN** a requester asks for the diagnosis of a failed build
- **THEN** the journal holds the request with their name, the repository, the number of the pull request and the commit

### Requirement: Milestones are recorded

The system SHALL record when a stage was requested, when an attempt of a run started, with its agent version, when a run ended and how, when a gate opened and closed, when a pull request opened, returned feedback, was merged or closed, when a review or a diagnosis was posted, when a failed build was repeated and how it was judged, and when a work item was blocked or ended.

#### Scenario: Run with two attempts

- **WHEN** the first attempt of a run is lost and the second succeeds
- **THEN** the journal holds both starts and one end

#### Scenario: Same state change repeated

- **WHEN** a command is repeated and changes nothing
- **THEN** the journal holds no second entry

#### Scenario: Review posted

- **WHEN** the review of a pull request is posted
- **THEN** the journal holds that with the reviewed commit, and none of the findings

#### Scenario: Diagnosis started by the factory

- **WHEN** the watched base branch breaks and a diagnosis starts
- **THEN** the journal holds the commit and the work item, and names no person

#### Scenario: Diagnosis posted

- **WHEN** a diagnosis is posted
- **THEN** the journal holds that with the commit, and nothing of its text

### Requirement: Entries and what they record exist together

The system SHALL write an entry in the same transaction as what it records. An action whose entry cannot be written SHALL NOT take effect.

#### Scenario: Entry cannot be written

- **WHEN** a person cancels a work item and the journal refuses the entry
- **THEN** the request fails, and the work item is as it was

#### Scenario: Action rolled back

- **WHEN** an action fails after its entry was written
- **THEN** neither remains

### Requirement: Transcripts can be proven after they are gone

The system SHALL keep the SHA-256 of the recorded content of each model call after the content was deleted.

#### Scenario: Transcript expired

- **WHEN** an auditor asks for provenance after the transcripts of the work item were deleted
- **THEN** each model call has the hash of its content, and the answer says that the content is deleted

#### Scenario: Copy of a transcript

- **WHEN** somebody presents a copy of the content of a model call, byte for byte as it was recorded
- **THEN** its SHA-256 is the one in the journal, and that of an altered copy is not

#### Scenario: Content never recorded

- **WHEN** a model call was recorded without its content
- **THEN** the journal holds no hash for it, and provenance names the missing content

### Requirement: Reading a transcript is recorded

The system SHALL record who read the transcript of which run, and when. It SHALL NOT return a transcript if it cannot record this.

#### Scenario: Auditor reads a transcript

- **WHEN** an auditor reads the transcript of a run
- **THEN** the journal holds the run, the time and the name of the auditor

#### Scenario: Reading cannot be recorded

- **WHEN** the journal refuses the entry
- **THEN** the request fails, and no content is returned

### Requirement: The journal is append-only

The system SHALL refuse to change or delete entries of the journal, also when its own code or a statement by hand tries it by mistake. This does not cover a person who administers the database.

#### Scenario: Attempt to change

- **WHEN** a statement tries to change, delete or truncate entries
- **THEN** it fails, and the entries stay as they were

### Requirement: The journal holds no content

The system SHALL NOT write intents, answers, comments, findings, reasons given by agents, prompts, tool arguments, tool results or secrets to the journal.

#### Scenario: Tester finds defects

- **WHEN** a run ends with defects
- **THEN** the entry says that it found defects, and does not hold the findings

#### Scenario: Person answers a question

- **WHEN** a person answers a blocked work item
- **THEN** the entry says who answered, and does not hold the answer

### Requirement: Only operators and auditors read the audit trail

The system SHALL let only operators and auditors read provenance and the journal.

#### Scenario: Auditor reads the journal

- **WHEN** an auditor asks for the entries of a work item
- **THEN** they are returned in the order in which they were written

#### Scenario: Requester

- **WHEN** a requester asks for provenance or for entries, also of their own work item
- **THEN** the request is refused

#### Scenario: Process asks

- **WHEN** an agent worker or a gateway asks for provenance or for entries
- **THEN** the request is refused

### Requirement: Plans and tasks are part of the trail

The system SHALL record in the journal when a plan is accepted, with the number of its tasks and without their text, and the task of each run. The provenance of a change SHALL name the plan, and for each task the runs that worked on it and what they produced.

#### Scenario: Provenance of planned work

- **WHEN** an auditor asks for the provenance of a change that three tasks made
- **THEN** it names the plan with the run that wrote it, each task with its runs and agent versions, and the runs that resolved conflicts

#### Scenario: No content in the journal

- **WHEN** a plan is accepted
- **THEN** its entry holds no title or description of a task

### Requirement: Decisions about requirements and iterations are recorded

The system SHALL record who wrote a version of a requirement, changed its priority, started its work, submitted, approved or refused a scope or a change of it, and started, ended or closed an iteration, with the project, the numbers and versions concerned and what was decided about unfinished work. It SHALL record that an iteration ended because its time was over without naming a person. The entries SHALL hold no text of a requirement, goal or comment.

#### Scenario: Scope approved

- **WHEN** a product owner approves the scope of an iteration
- **THEN** the journal holds the project, the iteration, the role, their name and the digest of the scope

#### Scenario: Requirement returned

- **WHEN** a person closes an iteration and returns a requirement to the backlog
- **THEN** the journal holds the decision with their name, and the cancelled work items have entries of their own

#### Scenario: Provenance of a change

- **WHEN** an auditor asks for the provenance of a change that implements a requirement
- **THEN** the answer names the requirement with its version, and the iteration if there was one

### Requirement: Changes of workflows are recorded

The system SHALL record who published or retired a workflow version in the portal, and when, with the name from the authenticated identity. The entry of a publication SHALL hold the difference to the version that it is based on.

#### Scenario: Workflow version published

- **WHEN** an operator publishes a workflow version in the portal
- **THEN** the journal holds the version, the one it is based on, each changed setting with its old and new value, whether it has less control, the projects that move to it and the name of the operator, and not the reason

#### Scenario: Workflow version retired

- **WHEN** an operator retires a workflow version
- **THEN** the journal holds the version and their name, and not the reason

#### Scenario: Refused publication

- **WHEN** a publication is refused
- **THEN** the journal holds no publication

### Requirement: Releases are recorded

The system SHALL record who prepared, changed, submitted, took back, approved, refused or cancelled a release or made a statement for it, when its tags were created, and each deployment with its environment and whether the platform or a person reported it. The entries SHALL hold the project, the version and the digest, and no text of notes, statements or comments. The provenance of a change SHALL name its release and its deployments.

#### Scenario: Release signed

- **WHEN** a QA lead signs a release
- **THEN** the journal holds the project, the version, the role, their name and the digest

#### Scenario: Statement made

- **WHEN** a person explains a change from outside the factory
- **THEN** the journal holds which change and their name, and not the explanation

#### Scenario: Provenance of a deployed change

- **WHEN** an auditor asks for the provenance of a work item whose release is in production
- **THEN** the chain goes on from the merge commit to the release, its approvals and the deployment

#### Scenario: Merged and not released

- **WHEN** an auditor asks for a merged work item of a project with releases that is in none yet
- **THEN** the answer says so, and does not call the release missing

### Requirement: Signatures are recorded

The system SHALL record for each approval whether it was signed. It SHALL NOT record passwords or confirmations, nor refused attempts to sign as decisions.

#### Scenario: Signed and unsigned

- **WHEN** an auditor reads the decisions of a work item
- **THEN** each approval says whether it was signed

### Requirement: Campaigns are recorded

The system SHALL record who started, stopped, resumed and ended a campaign and who left out a repository, and that the factory stopped one, with the cause. The entries SHALL hold no text of the brief or of a reason. The provenance of a work item of a campaign SHALL name the campaign, the digest of its brief, and who approved it and when.

#### Scenario: Stopped by its failures

- **WHEN** a campaign stops because of its failure rate
- **THEN** the journal holds the campaign, the cause and the figures, and names no person

#### Scenario: Change of a campaign

- **WHEN** an auditor asks for the provenance of a merged change of a campaign
- **THEN** it leads to the campaign and the person who approved its brief, and no specification is called missing

### Requirement: Work from issues is traceable

The provenance of a work item from an issue SHALL name the issue, the account that set the label and when. An answer given in an issue SHALL be in the journal under the name of the person in the factory.

#### Scenario: Change from an issue

- **WHEN** an auditor asks for the provenance of a merged change that began with an issue
- **THEN** it leads to the issue and the person who set the label

#### Scenario: Answer in an issue

- **WHEN** a requester answers a question in the issue
- **THEN** the journal holds the answer as an action with their name, and not its text

#### Scenario: Label without effect

- **WHEN** a person without permission sets the label
- **THEN** the journal holds nothing about it

### Requirement: Automatic merges are recorded

The system SHALL record with each merge whether the factory did it. For its own merges it SHALL record the merged head, the tier, the policy version, the checks that passed, and whether the merge was drawn for review. The provenance of a change SHALL show the same, with the review and who gave it, and SHALL NOT name the missing person as a missing link.

#### Scenario: Merged by the factory

- **WHEN** the factory merges a pull request
- **THEN** the journal holds the merge with its grounds, and names no person

#### Scenario: Merged by a person

- **WHEN** a person merges a pull request in a project that allows automatic merging
- **THEN** the journal names that person, as before

#### Scenario: Merge from an earlier release

- **WHEN** a person asks for the provenance of a change that was merged before this release
- **THEN** it is shown as before

### Requirement: Decisions about automatic merging are recorded

The system SHALL record who stopped automatic merging and who lifted the stop, who changed the setting of a project, and who reviewed a merged change with which result, and when. It SHALL NOT record the reason or the description of a defect.

#### Scenario: Stopped and lifted

- **WHEN** one person stops automatic merging, and another one lifts the stop
- **THEN** the journal holds both with their names

#### Scenario: Defect found

- **WHEN** a person finds a defect in a merged change
- **THEN** the journal holds the work item, the result and their name, and nothing of the description
