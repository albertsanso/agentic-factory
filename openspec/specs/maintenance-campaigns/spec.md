# maintenance-campaigns Specification

## Purpose

Completes fleet-wide maintenance with one request and one overview, without taking any control away from the projects whose repositories it changes.

## Requirements

### Requirement: Campaigns describe one change

The system SHALL let an operator describe a campaign with a title, instructions, at least one acceptance criterion, what makes a repository affected, and its limits. All of it SHALL be changeable until the campaign starts, and nothing but the budget afterwards.

#### Scenario: No criterion

- **WHEN** an operator starts a campaign without an acceptance criterion
- **THEN** it is refused with the reason, and no work item is created

#### Scenario: Change after the start

- **WHEN** an operator changes the instructions of a started campaign
- **THEN** it is refused, as work already follows them

#### Scenario: Limits left out

- **WHEN** an operator names no limits
- **THEN** the campaign gets the defaults of the factory and shows them

### Requirement: Affected repositories are found

The system SHALL search every configured repository that delivers pull requests for a known vulnerability by its ID, a dependency by its name, or a text in chosen paths. It SHALL use no model, and SHALL show for each match the file and, for a dependency, the version.

#### Scenario: Advisory

- **WHEN** an operator names the CVE or GHSA ID of a vulnerability
- **THEN** the repositories whose build files name an affected version are listed with package, version and file

#### Scenario: Dependency already updated

- **WHEN** a repository has the named dependency only in the target version
- **THEN** it is listed as not affected

#### Scenario: Version not readable

- **WHEN** a repository names the dependency with a version that its build file alone does not tell
- **THEN** it is listed as affected with an unknown version

#### Scenario: Repository without pull requests

- **WHEN** a configured repository does not deliver pull requests
- **THEN** it cannot be chosen, and the reason is shown

### Requirement: Searches do not claim more than they know

The system SHALL list a repository that could not be searched completely as not known, with the reason, and never as not affected.

#### Scenario: Build files that are not supported

- **WHEN** an operator searches for a dependency and a repository has build files that the search cannot read, such as those of Gradle, and no match in others
- **THEN** it is listed as not known, and the files are named

#### Scenario: Search fails

- **WHEN** the search of a repository still fails after its last attempt
- **THEN** it is listed as not known with the reason, and the other repositories are searched

### Requirement: A person confirms the repositories

The system SHALL start a campaign only for the repositories that an operator chose, with the brief and the list that they saw. They SHALL be able to leave out a found repository and to add one that was not found.

#### Scenario: Repository added

- **WHEN** an operator adds a repository that is listed as not known
- **THEN** it takes part like the others, and is marked as added by a person

#### Scenario: Changed meanwhile

- **WHEN** another operator changed the campaign after it was shown
- **THEN** the start is refused, and the current state is shown

### Requirement: Campaigns cover all targets

The system SHALL create one work item for each chosen repository, whose result is one pull request, and SHALL report the state of all: waiting, in progress, in review, merged, without a need for a change, blocked or cancelled.

#### Scenario: Repository blocked

- **WHEN** the change fails in one repository
- **THEN** the others continue within the limits, and the campaign shows the one that needs help with the reason

#### Scenario: Nothing to change

- **WHEN** the work in a repository ends without a change
- **THEN** the campaign shows it as done without a need for a change, and no pull request is opened

#### Scenario: Repository cannot start

- **WHEN** a waiting repository is no longer configured or no longer delivers pull requests
- **THEN** it keeps waiting with the reason, and holds up no other of its group

#### Scenario: Started twice

- **WHEN** the start of the work in a repository is repeated after a fault
- **THEN** the repository still has one work item of the campaign

### Requirement: The brief is approved once

The system SHALL take the start of a campaign as the approval of its brief by the person who starts it, who becomes the requester of its work items. Work SHALL start after the specification stage of its workflow, and every later stage, check and gate SHALL apply as for other work of the project.

#### Scenario: Many repositories

- **WHEN** a campaign starts in repositories whose workflow begins with a specification
- **THEN** no specification is written or approved for each of them, and the agents follow the brief with its criteria

#### Scenario: Risky change

- **WHEN** the change in one repository reaches a tier that needs approvals
- **THEN** the approvers of its project are asked, and the person who started the campaign cannot approve it

#### Scenario: Coverage

- **WHEN** the Tester has checked the change in a repository
- **THEN** the work item shows for each criterion of the brief which tests cover it

### Requirement: Projects keep their own specification

The system SHALL have a specification written and approved for each repository whose project has a risk class that requires one, or whose workflow requires a signature for it. That specification SHALL keep the criteria of the brief.

#### Scenario: Regulated project

- **WHEN** a campaign reaches a repository of such a project
- **THEN** its work starts with the specification stage, and the person who started the campaign approves the specification there

#### Scenario: Known before the start

- **WHEN** an operator looks at the chosen repositories
- **THEN** those that will need a specification of their own are marked

### Requirement: Campaigns run outside iterations

The system SHALL start a campaign with a repository whose project requires iterations only if the campaign says why the change cannot wait for the next one.

#### Scenario: Reason missing

- **WHEN** an operator starts such a campaign without a reason
- **THEN** it is refused, and the projects are named

### Requirement: Campaigns start small

The system SHALL finish a pilot group, which the operator chooses, before the remaining repositories start. The pilot SHALL be finished when the work in each of its repositories is done, cancelled or blocked.

#### Scenario: Pilot succeeds

- **WHEN** the pilot is finished and its failure rate is within the limit
- **THEN** the remaining repositories start, as far as the limits allow

#### Scenario: Pilot waits for a merge

- **WHEN** a pull request of the pilot is still open
- **THEN** no remaining repository starts

#### Scenario: Pilot fails

- **WHEN** the failure rate of the pilot exceeds its limit
- **THEN** the campaign stops and no further repository is touched

#### Scenario: No pilot

- **WHEN** an operator starts a campaign without a repository in its pilot
- **THEN** it is refused with the reason

### Requirement: Failures stop a campaign

The system SHALL stop a campaign after the pilot too, once the share of failed repositories among those that have ended or are blocked exceeds the limit. Work that is blocked or cancelled, also by closing its pull request, SHALL count as failed. A stopped campaign SHALL start nothing more; work that has started SHALL go on.

#### Scenario: Failures after the pilot

- **WHEN** the limit is 30% and 2 of 5 repositories have failed
- **THEN** the campaign stops, and names the failures

#### Scenario: Stopped by a person

- **WHEN** an operator stops a campaign
- **THEN** no further repository starts, and the open pull requests stay as they are

### Requirement: People resume stopped campaigns

The system SHALL start further repositories of a stopped campaign only after an operator resumed it with a reason. Failures from before SHALL then no longer count as failures.

#### Scenario: Resumed after failures

- **WHEN** an operator resumes a campaign that stopped after two failures
- **THEN** waiting repositories start, and the campaign stops again only when new failures exceed the limit

#### Scenario: Resumed without its pilot

- **WHEN** an operator resumes a campaign while work of its pilot is still in progress
- **THEN** the remaining repositories wait for the pilot

### Requirement: Campaigns respect capacity

The system SHALL limit the open work of campaigns in each project, and that of the campaign in all. Work SHALL count from its start until it ends, except while it is blocked without an open pull request.

#### Scenario: Team at its limit

- **WHEN** a project has reached its limit
- **THEN** its next repositories wait, and those of other projects start

#### Scenario: Two campaigns

- **WHEN** two campaigns have work in the same project
- **THEN** the work of both counts towards its limit

#### Scenario: Whole campaign at its limit

- **WHEN** the campaign has reached its limit for all projects
- **THEN** the next repository starts when other work ends

### Requirement: Campaigns have a budget

The system SHALL stop a campaign that has a budget once the recorded cost of its work has reached it. Work that has started SHALL go on within its own budgets.

#### Scenario: Budget used up

- **WHEN** the cost of a campaign reaches its budget
- **THEN** no further repository starts, and the campaign shows amount and cost

#### Scenario: Resumed with the same budget

- **WHEN** an operator resumes it without raising the budget
- **THEN** it is refused with the reason

### Requirement: Campaigns end

The system SHALL end a campaign when the work in every repository has ended. An operator SHALL be able to leave out a waiting repository, and to end the campaign earlier, with or without cancelling its open work.

#### Scenario: Last merge

- **WHEN** the last open pull request is merged and no repository waits
- **THEN** the campaign is done, and shows how many repositories were merged, needed no change and failed

#### Scenario: Ended early with its work

- **WHEN** an operator ends a campaign and cancels its open work
- **THEN** waiting repositories never start, and the open pull requests are closed as for any cancelled work

#### Scenario: Whole pilot left out

- **WHEN** an operator would leave out the last repository of a pilot of which none has started
- **THEN** it is refused, as nothing would be tried first

### Requirement: Campaigns are for operators

The system SHALL let only operators create and steer campaigns, and only operators and auditors read them. Whoever may read a work item SHALL see the title of its campaign, and nothing about other repositories.

#### Scenario: Member of a project

- **WHEN** a requester opens a work item of a campaign in their project
- **THEN** they see the campaign's title and the brief that the work follows, and a request for the campaign itself is refused
