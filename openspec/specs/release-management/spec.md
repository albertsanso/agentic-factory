# release-management Specification

## Purpose

Ensures that what reaches production was complete, signed off by the right people and can be explained later.

## Requirements

### Requirement: Releases collect merged work

The system SHALL let those who may submit intents to a project prepare a release with a version. A release SHALL have one commit for each repository of the project that delivers pull requests and has something new, by default the latest of the base branch. It SHALL hold every work item merged between the commit of the last signed release and this one. Work items SHALL be done at their merge and wait for no release.

#### Scenario: Work merged after sign-off started

- **WHEN** a work item is merged while the release waits for its sign-off
- **THEN** it goes into the next release

#### Scenario: Earlier commit chosen

- **WHEN** a person chooses a commit before the latest merges
- **THEN** the release holds only the work merged up to it, and the rest goes into the next one

#### Scenario: First release

- **WHEN** a repository was in no release yet and the person names no commit to start from
- **THEN** the release cannot be prepared, and the repository is named

#### Scenario: Commit that does not follow

- **WHEN** the chosen commit is not on the base branch, or does not descend from that of the last signed release
- **THEN** it is refused, and the repository is named

#### Scenario: Release still open

- **WHEN** the project has a release that is neither signed nor cancelled
- **THEN** no other one can be prepared, and the open one is named

#### Scenario: Version used before

- **WHEN** a person prepares a release with the version of another one of the project that was not cancelled
- **THEN** it is refused

#### Scenario: Workflow without releases

- **WHEN** the workflow version of the project has no rules for releases, or the project is the default one
- **THEN** no release can be prepared, and the reason is given

### Requirement: Everything between two releases is accounted for

The system SHALL compare the commits of a release with those of the last signed one, and SHALL name each change that did not come from a work item of the factory by its pull request or commit. It SHALL NOT leave any out without saying so.

#### Scenario: Pull request of a person

- **WHEN** a person merged their own pull request since the last release
- **THEN** the release names it as a change from outside the factory

#### Scenario: Squashed or rebased

- **WHEN** the pull request of a work item was merged by squashing or rebasing
- **THEN** its commits count as that work item, and not as changes from outside

#### Scenario: Merge not recorded yet

- **WHEN** the pull request of a work item was merged and the factory has not noticed it yet
- **THEN** the release says so, and its sign-off does not open until it was read again

#### Scenario: Too many commits

- **WHEN** more commits lie between the two than the system reads
- **THEN** the release is refused with the limit, and is not cut short

### Requirement: Incomplete releases are held

The system SHALL open the sign-off of a release only when every acceptance criterion of its work items is covered by a passing test, every change from outside the factory is explained, and the build of each of its commits passed. A statement of a person that says how a criterion was verified SHALL count in place of a test. Each open point SHALL be named.

#### Scenario: Pending test

- **WHEN** a criterion has a test that does not pass yet
- **THEN** the sign-off does not open, and the criterion is named

#### Scenario: Verified by a person

- **WHEN** a person states how they verified a criterion that no test covers
- **THEN** the criterion no longer holds the release, and is shown with the statement and its author, not as tested

#### Scenario: Broken build

- **WHEN** the build of a commit of the release is broken or still runs
- **THEN** the sign-off does not open, and the repository and the failed checks are named

#### Scenario: No checks

- **WHEN** no check ran for a commit of the release
- **THEN** the sign-off can open, and says that no build was seen

### Requirement: Releases need their sign-off

The system SHALL NOT let a release continue before every approver role named in the workflow has signed it. A decision SHALL name the exact content that the approver saw, each role SHALL be given by another person, and a person who made a statement for the release SHALL NOT sign it. The rules SHALL be those of the workflow version that the project had when the release was submitted.

#### Scenario: One of two signatures

- **WHEN** the release manager has signed and the QA lead has not
- **THEN** the release waits

#### Scenario: Own statement

- **WHEN** a person who explained a change of the release signs it
- **THEN** it is refused with the reason, and the release waits

#### Scenario: Refused

- **WHEN** an approver refuses the release with a comment
- **THEN** it can be changed and submitted again, earlier signatures no longer count, and all decisions stay on record

#### Scenario: Changed after a signature

- **WHEN** the release is taken back and its notes or commits change after one approver signed
- **THEN** both have to sign the new content

### Requirement: Signed releases are tagged

The system SHALL create a tag with the version on the signed commit of each repository after the last signature, and SHALL NOT create it before. It SHALL NOT start a deployment, and SHALL NOT move or delete a tag.

#### Scenario: Last signature

- **WHEN** the last required role signs
- **THEN** each repository of the release has a tag on exactly the signed commit

#### Scenario: Tag exists elsewhere

- **WHEN** a tag with that name exists on another commit
- **THEN** it stays as it is, the release names the repository, and can be cancelled as long as it has created no tag

#### Scenario: Platform refuses

- **WHEN** a rule of the repository forbids the tag
- **THEN** the release stays signed and shows the reason, and an operator can have it tried again

#### Scenario: Interrupted

- **WHEN** the system stops after it tagged one of two repositories
- **THEN** it tags the other one after its start, and nothing is tagged twice

### Requirement: Release notes are drafted and edited

The system SHALL compute the list of changes of a release from its requirements, work items and changes from outside, and SHALL show it with every release. An agent SHALL be able to draft release notes from it on request. People SHALL be able to edit the notes until the release is submitted, and a draft SHALL NOT replace what a person wrote unless they take it.

#### Scenario: Agent leaves something out

- **WHEN** a draft names no entry for a work item
- **THEN** the work item is shown as not mentioned, and stays in the list of changes

#### Scenario: Agent invents something

- **WHEN** a draft refers to a work item that is not in the release
- **THEN** the draft is rejected, and the notes stay as they were

#### Scenario: Without an agent

- **WHEN** nobody asks for a draft, or the agent fails
- **THEN** the release can be submitted with the list of changes or with notes that a person wrote

### Requirement: Audit packs are complete and fixed

The system SHALL produce, where the workflow asks for it, an audit pack with the traceability matrix, approvals, runs with agent versions, and test reports, and SHALL NOT change it after the sign-off. The approvers SHALL sign its content, and the pack SHALL hold their signatures. It SHALL name links that are missing, SHALL hold no content of conversations or tool calls, and SHALL be kept without a time limit.

#### Scenario: Missing link

- **WHEN** a change cannot be traced to a requirement, an urgent reason or a statement of a person
- **THEN** the pack is not complete, the change is named, and the sign-off does not open

#### Scenario: Download

- **WHEN** an auditor downloads the pack twice, also a year later
- **THEN** both are the same byte for byte, and the hash of each file is in its manifest

#### Scenario: Attempt to change

- **WHEN** a statement tries to change or delete a file of a pack
- **THEN** it fails, and the pack stays as it was

#### Scenario: Not allowed

- **WHEN** a member of the project who is neither operator, auditor nor approver of the release asks for the pack
- **THEN** it is refused, and the traceability matrix is still shown to them

### Requirement: Deployments are recorded

The system SHALL record the environment, version and time of each deployment for the work items in the release. It SHALL read them from the platform for a repository that names its production environment, and SHALL accept them from people and pipelines over the API, marked as reported with the name of the caller.

#### Scenario: Release deployed

- **WHEN** a release reaches production
- **THEN** its work items show as deployed, with that version

#### Scenario: Two repositories

- **WHEN** one of two repositories of a release is deployed to production
- **THEN** its work items show as deployed, and the release names the repository that is not

#### Scenario: Deployed before the sign-off

- **WHEN** the commit of a release was deployed to production before the last signature
- **THEN** the deployment is recorded, and the release says that it came before the sign-off

#### Scenario: Rollback

- **WHEN** an earlier release is deployed to production again
- **THEN** that deployment is recorded too, and the environment shows the earlier version

#### Scenario: Failed deployment

- **WHEN** the platform reports that a deployment failed
- **THEN** the work items do not show as deployed

#### Scenario: Reported twice

- **WHEN** a pipeline reports the same deployment twice
- **THEN** it is recorded once

### Requirement: Releases respect project access

The system SHALL answer everything about the releases of a project to people without access to it as if the project did not exist.

#### Scenario: Outsider

- **WHEN** a requester who is not a member of the project asks for one of its releases, or tries to sign it
- **THEN** the answer is the same as for a project that does not exist, and nothing changes
