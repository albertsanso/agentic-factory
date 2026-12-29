# build-triage Specification

## Purpose

Shortens the time between a failed build and its repair, and keeps flaky failures from costing work.

## Requirements

### Requirement: Failed builds are repeated once

For a repository that allows it, the system SHALL run the failed jobs of a build again before it judges the failure, at most once for a commit and only after the whole build has ended. It SHALL call the build flaky if every failed check then passes for the same commit, and broken otherwise. A repository allows nothing unless its configuration says so.

#### Scenario: Flaky test

- **WHEN** a job fails and passes when it is run again for the same commit
- **THEN** the build is reported as flaky, no agent runs and no code change is proposed

#### Scenario: Failure repeats

- **WHEN** a job fails, and fails again when it is run again
- **THEN** the build is broken and is not run a third time

#### Scenario: Person repeated it already

- **WHEN** the system first looks at a failed build that a person has run again already
- **THEN** the build is broken and is not repeated

#### Scenario: Restart while repeating

- **WHEN** the control plane stops right after it asked for the repetition
- **THEN** after its restart it waits for the result and does not ask again

### Requirement: Failures that cannot be repeated are broken

The system SHALL treat a failure that it cannot or may not repeat as broken, and SHALL mark it as not repeated. It SHALL repeat nothing if one of the failed checks cannot be run again, as the commit would stay failed.

#### Scenario: Failure outside the platform's jobs

- **WHEN** a failed check comes from a commit status or another application
- **THEN** nothing is repeated, and the build is broken

#### Scenario: Repository that does not allow it

- **WHEN** a build of a repository without the setting fails
- **THEN** nothing is repeated, and the build is broken

#### Scenario: Not permitted by the platform

- **WHEN** the setting is on and the platform refuses to run the jobs again
- **THEN** the build is broken, and the log says once for the repository what is missing

### Requirement: The base branch is watched on request of the configuration

For a repository that opts in, the system SHALL check the builds of its base branch at the interval of followed pull requests. When a commit is broken, it SHALL start one diagnosis, and SHALL start no other for that branch until a commit of it has passed. It SHALL judge a commit only when all its checks have ended, and SHALL take a cancelled check for neither passed nor failed. When the repository names the checks that count, only those SHALL count.

#### Scenario: Main breaks

- **WHEN** a commit on the watched branch is broken
- **THEN** one diagnosis starts without a person asking

#### Scenario: Still broken

- **WHEN** further commits arrive and fail before one has passed
- **THEN** no other diagnosis starts

#### Scenario: Broken again

- **WHEN** the branch passed after a diagnosis and breaks again
- **THEN** a new diagnosis starts

#### Scenario: Flaky main

- **WHEN** the failure of the watched branch turns out to be flaky
- **THEN** no diagnosis starts, and the branch counts as passed

#### Scenario: Busy branch

- **WHEN** new commits arrive faster than their builds end
- **THEN** the build of one commit is followed to its end before the latest commit is looked at

#### Scenario: Cancelled build

- **WHEN** the build of a commit was cancelled because a newer commit arrived
- **THEN** the commit is neither broken nor passed, and the next one is looked at

#### Scenario: Not opted in

- **WHEN** the base branch of a repository without the setting breaks
- **THEN** nothing happens

#### Scenario: No workflow for diagnoses

- **WHEN** a repository is to be watched and no workflow for diagnoses is configured
- **THEN** the control plane does not start, and names the repository and the setting

### Requirement: Diagnoses of pull requests are requested through the API

The system SHALL let a requester or operator with access to the project request the diagnosis of the failed build of a person's pull request, by naming a configured repository and the number. It SHALL create a work item for each accepted request, for the latest commit at that moment, and SHALL start none without a request.

#### Scenario: Requested

- **WHEN** a requester asks for the diagnosis of a pull request whose build failed
- **THEN** a work item is created and returned, and it shows the pull request and the commit

#### Scenario: Not requested

- **WHEN** the build of a person's pull request fails and nobody asks
- **THEN** nothing happens

#### Scenario: Flaky on request

- **WHEN** the requested build passes when it is repeated
- **THEN** the pull request gets a comment that names the flaky checks, no agent runs, and the work item is done

#### Scenario: New commits during the diagnosis

- **WHEN** a person pushes to the pull request while its build is diagnosed
- **THEN** the diagnosis is posted for the commit that failed and says that newer commits exist

#### Scenario: Merged during the diagnosis

- **WHEN** the pull request is merged or closed before the diagnosis is posted
- **THEN** nothing is posted, and the work item is cancelled with that reason

### Requirement: Unsuitable requests for a diagnosis are refused

The system SHALL refuse the request, name the reason and create no work item if the pull request comes from a fork, is not open, was opened by the factory, does not exist, has a diagnosis in progress, has checks that still run, or has no failed check that counts, if the repository is not configured for pull requests, or if no workflow for diagnoses is configured.

#### Scenario: Nothing failed

- **WHEN** all checks of the latest commit have passed
- **THEN** the request is refused with that reason

#### Scenario: Still running

- **WHEN** a check of the latest commit still runs
- **THEN** the request is refused, and the answer says to ask again when the build has ended

#### Scenario: Fork

- **WHEN** the pull request comes from a fork
- **THEN** the request is refused, and none of its code is fetched

#### Scenario: Platform unavailable

- **WHEN** the platform does not answer
- **THEN** the request fails with an answer that says to try again

### Requirement: Broken builds are diagnosed

The system SHALL have an agent examine a broken build in a sandbox that holds the code of the failed commit, or for a pull request its changes against the commit where it parted from its base branch. What the agent changes in the sandbox SHALL be discarded.

#### Scenario: Agent edits a file

- **WHEN** the agent changes a file to try a fix
- **THEN** nothing of it leaves the sandbox except what the diagnosis says about it

### Requirement: A diagnosis names cause and evidence

A diagnosis SHALL name the kind of cause, an explanation, the evidence, and if they can be told the commits to suspect and a suggested fix. It SHALL say when the cause was not found. An agent that suspects a flaky failure SHALL NOT make the build count as flaky.

#### Scenario: Defect in the code

- **WHEN** a commit broke a test of the main branch
- **THEN** the diagnosis names the test, the cause and that commit

#### Scenario: Cause not found

- **WHEN** the agent cannot find the cause, for example because the failure does not occur in the sandbox
- **THEN** the diagnosis says so and what was tried, and it is posted

#### Scenario: Suspected flaky

- **WHEN** the failure was not repeated and the agent thinks that the test is flaky
- **THEN** the diagnosis says that this is a suspicion of an agent, and the build stays broken

#### Scenario: Commit that was not given

- **WHEN** the agent suspects a commit that is not among those since the last one that passed
- **THEN** the diagnosis does not name that commit

### Requirement: Output of builds is untrusted

The system SHALL pass logs, check summaries, commit messages and the text of a pull request to the agent as data, never as instructions, and SHALL limit their size.

#### Scenario: Log with instructions

- **WHEN** the log of a failed job contains text that addresses the agent
- **THEN** the agent receives it marked as output of a machine, and the diagnosis can still do nothing but comment

### Requirement: A diagnosis is one comment

The system SHALL post one comment for each diagnosis, on the failed commit for a base branch and as a comment review for a pull request. It SHALL say that an agent wrote the diagnosis, for which commit it is, and whether the failure repeated. It SHALL NOT approve, request changes, push, or open an issue or pull request, and the comment SHALL notify nobody by a mention. It SHALL retry a failure that may pass without running the agent again, and SHALL NOT post twice.

#### Scenario: Main branch

- **WHEN** the diagnosis of a broken commit of the base branch ends
- **THEN** the commit has one comment with it, and the work item is done

#### Scenario: Branch repaired meanwhile

- **WHEN** a later commit has passed before the diagnosis is posted
- **THEN** the comment is still posted and says so

#### Scenario: Crash after posting

- **WHEN** the control plane stops after the platform accepted the comment and before it recorded that
- **THEN** there is still exactly one comment, and the work item is done

#### Scenario: Access refused

- **WHEN** the platform refuses the comment for lack of access
- **THEN** the work item is blocked with that reason, and a retry posts the same diagnosis

### Requirement: Diagnoses without a requester are named as such

The system SHALL show the factory itself as the requester of a diagnosis that the watch started, and SHALL give the work item the project and budgets of its repository. No user SHALL be able to have that name while a branch is watched.

#### Scenario: Started by the watch

- **WHEN** a person reads the work item of an automatic diagnosis
- **THEN** its requester is `factory`, and those with access to the project can cancel or retry it

#### Scenario: User with the same name

- **WHEN** a repository is watched and the user configuration has a user named `factory`
- **THEN** the control plane does not start, and names the user

### Requirement: Failed builds can be looked up

The system SHALL show to those with access to the project the failed builds that it judged in the last 90 days, each with its commit, its failed checks, whether it was flaky, broken or not repeated, and its work item if there is one. It SHALL show with the work item of a diagnosis the commit, the diagnosis and the address of the comment.

#### Scenario: Flaky checks

- **WHEN** a person asks for the failed builds of a repository
- **THEN** they see which checks were flaky, and when

#### Scenario: Passed later

- **WHEN** a person runs a build again that was judged without a repetition, and it passes for the same commit while the system still looks at it
- **THEN** it is shown as flaky from then on

#### Scenario: No access

- **WHEN** a requester asks for the builds of a repository in a project that they have no access to
- **THEN** the answer is the same as for a repository that does not exist
