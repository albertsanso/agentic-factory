# agent-administration Specification

## Purpose

Lets operators create agent versions, see which ones do the work and how well, and decide on releases, without files, a restart or the API.

## Requirements

### Requirement: Versions in use are visible

The system SHALL list to operators and auditors the released version of each role and the version in canary, each with its model, effort, tools, whether its changes are kept, latest evaluation score, average cost per work item and state. It SHALL name every value that is missing, with the reason.

#### Scenario: Two versions of one role

- **WHEN** a canary of the Coder is running
- **THEN** both versions are listed, one as released and one as canary with its repositories

#### Scenario: Never evaluated

- **WHEN** a version has no complete evaluation
- **THEN** its score is shown as missing, not as zero

#### Scenario: Role without a suite

- **WHEN** the role of a version has no suite
- **THEN** its score is shown as missing because there is no suite

#### Scenario: Call without a known price

- **WHEN** a model call behind the average cost had no known price
- **THEN** the cost is shown as a lower bound

#### Scenario: Requester

- **WHEN** a requester opens the console or asks for a prompt
- **THEN** the request is refused

### Requirement: The versions of a role are visible

The system SHALL show operators and auditors every published version of a role with its settings and prompt, where it came from, who published and approved it, its evaluations, releases and canaries, and the difference between any two versions.

#### Scenario: Two versions compared

- **WHEN** a person compares two versions of a role
- **THEN** they see each changed setting with both values, and the changed lines of the prompt

#### Scenario: Version from a folder

- **WHEN** a version was published from a folder
- **THEN** it is shown as such, and no person is named as its publisher

### Requirement: Canaries are compared with the version they would replace

The system SHALL compare a canary with the version that was released when it started, on the share of pull requests accepted without changes, rework rounds, cost and run time per work item. It SHALL take the baseline from work in the repositories of the canary that started within 90 days before it. It SHALL count only work that has ended, by the same definition of acceptance as the key figures of the factory, and SHALL show the number of work items and the period on both sides.

#### Scenario: Few results

- **WHEN** either side has fewer ended work items than the number from which the canary is judged
- **THEN** the comparison says that there are too few results to compare, and still shows the figures

#### Scenario: Enough results

- **WHEN** both sides have enough ended work items
- **THEN** both values and their difference are shown with the counts, and the system names no winner

#### Scenario: Work still open

- **WHEN** work items of the canary have not ended
- **THEN** they are in no figure, and their number is shown

#### Scenario: No baseline

- **WHEN** the released version did no work in these repositories in that time
- **THEN** the baseline is shown as missing with that reason

#### Scenario: Run times not recorded

- **WHEN** runs of the baseline ended before run times were recorded
- **THEN** the run time leaves them out and says how many

### Requirement: Versions can be published in the portal

The system SHALL let an operator, and never an agent, create a version from a published one of the same role by changing its prompt, model, effort, tools, limit of tool calls or context limit, and publish it without a restart. It SHALL check it by the rules for definitions from folders, SHALL take every other setting from the version it is based on, and SHALL show the difference and the effect before it is published. The version SHALL NOT change afterwards.

#### Scenario: New prompt

- **WHEN** an operator publishes a version with a changed prompt
- **THEN** it is available without a restart, and the record holds the person, the time, their reason, the version it is based on and the difference

#### Scenario: Not valid

- **WHEN** a version names a model without a price
- **THEN** it is not published, and the reason names the model

#### Scenario: Nothing changed

- **WHEN** an operator publishes a version that equals a published one of the role
- **THEN** it is refused, and the equal version is named

#### Scenario: Agent tries to publish

- **WHEN** a request to publish carries the identity of a run or an agent worker
- **THEN** it is refused and recorded

#### Scenario: Restart

- **WHEN** the system restarts after a version was published in the portal
- **THEN** the version is still there, and what was released stays released

### Requirement: Published versions wait for a decision

The system SHALL give no work to a version published in the portal until an operator releases it or starts a canary of it, under the rules that hold for every version.

#### Scenario: Published and not released

- **WHEN** a work item starts after a version was published in the portal
- **THEN** its runs use the released version

### Requirement: Numbers of portal versions are separate

The system SHALL number versions published in the portal itself, in a range that definition folders cannot use, so that a version that arrives in a folder never has the number of one from the portal.

#### Scenario: Upgrade brings a new version

- **WHEN** an operator published a version based on 1.3.0, and a later release of the factory ships a folder 1.3.1 or 1.4.0 of the role
- **THEN** the system starts, and all versions exist next to each other

#### Scenario: Folder in the reserved range

- **WHEN** a new folder has a number of the range for the portal
- **THEN** the system does not start, and names the folder and the range

### Requirement: More tools need a second person

The system SHALL keep a version published in the portal from every run, including those of evaluations, if no approved version of its role has all of its tools, until an operator other than its publisher approves it. It SHALL let any operator decline it with a reason, which is final. It SHALL record who decided and when.

#### Scenario: Tool that the role never had

- **WHEN** an operator publishes a version of the Analyst with a tool that no version of the Analyst had
- **THEN** the version waits for approval, and it can be neither evaluated, released nor given a canary

#### Scenario: Own version

- **WHEN** the publisher of a version tries to approve it
- **THEN** it is refused with that reason

#### Scenario: Fewer tools

- **WHEN** a version has only tools that one approved version of its role has
- **THEN** it needs no approval

#### Scenario: Based on a version that waits

- **WHEN** a version takes over the additional tools of a version that still waits or was declined
- **THEN** it waits for its own approval

#### Scenario: Known before publishing

- **WHEN** an operator adds such a tool in the form
- **THEN** the portal says before publishing that a second person must approve, and names the tool

### Requirement: Decisions about versions can be made in the portal

The portal SHALL let an operator start and stop evaluations, start and withdraw canaries, release a version and return to an earlier one, and approve or decline a version. For each action that is not possible it SHALL show the reason that the system gives, and before each action it SHALL say what it does to new work and to work in progress.

#### Scenario: One suite failed

- **WHEN** a version failed its evaluation on one suite
- **THEN** it cannot be released, and the suite and its failed tasks are named

#### Scenario: Evaluation running

- **WHEN** a version is being evaluated
- **THEN** its progress and cost so far are shown in place of the button to start one

#### Scenario: Rolled back

- **WHEN** an operator returns to an earlier version while the present one works on runs
- **THEN** that work finishes with the present version, and new work gets the earlier one

#### Scenario: Decided by somebody else

- **WHEN** a canary fell back while an operator was looking at it, and they release its version
- **THEN** the portal shows why this was refused and the present state

#### Scenario: Auditor

- **WHEN** an auditor opens the console
- **THEN** they see everything that an operator sees, and no action
