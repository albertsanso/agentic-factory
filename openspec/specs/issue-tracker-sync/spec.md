# issue-tracker-sync Specification

## Purpose

Lets teams start work of the factory from the issue tracker that they already use, and follow and answer it there.

## Requirements

### Requirement: Labelled issues start work

The system SHALL start one work item for an open issue of a configured repository when a person who may submit intents to its project sets the configured label. That person SHALL be the requester.

#### Scenario: Label set

- **WHEN** a user with access to the project sets the label on an open issue
- **THEN** one work item starts under their name in the factory, and the issue links to it

#### Scenario: Seen twice

- **WHEN** the factory sees the same label again, also after a restart in the middle of starting
- **THEN** there is one work item

#### Scenario: Issue of an outsider

- **WHEN** a user sets the label on an issue that somebody unknown to the factory wrote
- **THEN** the work starts, and the user who set the label is the requester

#### Scenario: Label removed in time

- **WHEN** the label is removed before the factory has seen it
- **THEN** no work starts

#### Scenario: Pull request with the label

- **WHEN** the label is set on a pull request
- **THEN** nothing starts

#### Scenario: Labels from before

- **WHEN** issues of a repository are switched on and some carry the label already
- **THEN** no work starts for them until somebody sets the label again

### Requirement: Work that cannot start is explained

The system SHALL start nothing for a label that was set by somebody who may not submit intents to the project, or for an intent that would be refused over the API, and SHALL say so once in the issue. It SHALL NOT say whether the person or the project is known to the factory.

#### Scenario: Unauthorised label

- **WHEN** a person without permission sets the label
- **THEN** no work starts, and the issue says that their account may not start work here

#### Scenario: Label set by an issue template

- **WHEN** a template sets the label for an outsider who opens an issue
- **THEN** no work starts, as for a label that they set themselves

#### Scenario: Project that requires iterations

- **WHEN** the label is set in a project that accepts intents only with a reason why they are urgent
- **THEN** no work starts, and the issue leads to the portal, where a reason can be given

#### Scenario: Repositories cannot be asked for

- **WHEN** the configured repositories cannot be read at that moment
- **THEN** nothing is said in the issue, and the work starts once they can

### Requirement: The requester vouches for the text

The system SHALL take the title and the description of the issue as they were when the label was set, and SHALL start nothing if they changed since. It SHALL leave out what the issue does not show to its readers, and SHALL mark the text for the agents as words of people that change none of their rules.

#### Scenario: Edited after the label

- **WHEN** somebody edits the description after the label was set and before the work started
- **THEN** no work starts, and the issue asks to set the label again

#### Scenario: Edited after the start

- **WHEN** the issue is edited after its work started
- **THEN** the work keeps the text that it started with, which the work item shows

#### Scenario: Hidden text

- **WHEN** the description holds an HTML comment or invisible characters
- **THEN** they are not in the text of the work item

#### Scenario: Comments of others

- **WHEN** the issue has comments when the label is set
- **THEN** they are not part of the work

### Requirement: An issue has one piece of open work

The system SHALL NOT start further work for an issue whose work has not ended. Once it has ended, setting the label again SHALL start new work.

#### Scenario: Label set again during the work

- **WHEN** the label is removed and set again while the work of the issue goes on
- **THEN** no second work item starts

#### Scenario: Second attempt

- **WHEN** the work of an issue was cancelled and a user removes the label and sets it again
- **THEN** a new work item starts from the present text

### Requirement: Open work from issues is limited

The system SHALL start work of a repository from its issues only while fewer than a configured number of them have open work. Blocked work SHALL NOT count. The others SHALL wait in the order in which they were labelled.

#### Scenario: Many issues at once

- **WHEN** a user sets the label on more issues than the limit
- **THEN** work starts for the first ones, and the other issues say that they wait

#### Scenario: Room again

- **WHEN** work of one issue ends while others wait
- **THEN** the one that has waited longest starts

#### Scenario: Label removed while waiting

- **WHEN** the label of an issue that waits is removed, or the issue is closed
- **THEN** its work does not start

### Requirement: Progress returns to the issue

The system SHALL keep one comment in the issue that says what the work is doing now, with links to the work item and its pull request. It SHALL add a comment of its own only when the requester is needed, when the pull request opens for the first time, and when the work ends without a merge.

#### Scenario: Stage changes

- **WHEN** the work enters another stage
- **THEN** the comment about its progress is changed, and no further one is added

#### Scenario: Specification waits

- **WHEN** the specification waits for approval
- **THEN** a comment names the requester and links to the specification, and no comment can approve it

#### Scenario: Pull request opened

- **WHEN** the pull request of the work opens
- **THEN** a comment links to it, and later rounds of rework add none

#### Scenario: Work cancelled

- **WHEN** the work is cancelled, or its pull request is closed without a merge
- **THEN** a comment says so, and the issue stays open

#### Scenario: Tracker not available

- **WHEN** GitHub does not answer while the work moves on
- **THEN** the work is not held up, and the issue shows the present state once GitHub answers

#### Scenario: Stopped while posting

- **WHEN** the factory stops after a comment was posted and before it noted that
- **THEN** the comment is found again and not posted twice

### Requirement: Similar open work is pointed out

The system SHALL link, in the comment about the progress, to open work of the repository that seems to ask for the same, as far as the requester may see it. The links SHALL hold no title. Similar work SHALL NOT keep the work from starting.

#### Scenario: Same request in two issues

- **WHEN** a second issue that asks for the same gets the label
- **THEN** its work starts, and its issue links to the work item of the first

### Requirement: Questions are answered in the issue

The system SHALL post why work is blocked in the issue, and SHALL take the next comments of the requester there as the answer. An answer in an issue SHALL have the effect and the record of one in the portal.

#### Scenario: Answer in the issue

- **WHEN** the requester answers a question in the issue
- **THEN** the blocked work item continues with the answer, and the question says that it was answered

#### Scenario: Comment of somebody else

- **WHEN** another person comments below the question
- **THEN** the work stays blocked

#### Scenario: Answered in the portal

- **WHEN** the question was answered in the portal and the requester comments in the issue afterwards
- **THEN** the comment is not taken as an answer, and the question in the issue says that it is closed

#### Scenario: Blocked for another question

- **WHEN** the work was blocked again for something else before the factory saw a comment
- **THEN** the comment does not answer the new question

#### Scenario: Edited comment

- **WHEN** the comment of the requester was edited, by them or somebody else
- **THEN** it is not taken as an answer, and the question asks for a new comment

#### Scenario: Requester lost access

- **WHEN** the requester may not submit intents to the project of the work any more and comments
- **THEN** the work stays blocked

### Requirement: Comments of the factory cause nothing by themselves

The system SHALL show words of agents in an issue so that they mention nobody, refer to no other issue and load nothing, and SHALL mark them as written by an agent. It SHALL never take a comment of its own as an answer.

#### Scenario: Question with a mention

- **WHEN** the question of an agent holds the name of an account, an issue number and an image
- **THEN** nobody is notified by it, nothing is linked and nothing is loaded

### Requirement: The tracker is optional and least trusted

The system SHALL read and write issues only of repositories that are configured for it, with a credential that is limited to the issues of that repository. A tracker that fails or refuses SHALL NOT hold up other work.

#### Scenario: Not configured

- **WHEN** no repository has issues configured
- **THEN** the factory asks GitHub for no issue and needs no further permission

#### Scenario: Permission not accepted

- **WHEN** the installation of the App has not accepted the permission for issues
- **THEN** the log names the repository and the permission, and pull requests are delivered as before

#### Scenario: Wrong setting

- **WHEN** issues are configured for a repository without pull requests, or the portal has no address
- **THEN** the control plane does not start, and names the setting

#### Scenario: Shared account

- **WHEN** issues are configured and two users of the factory have the same GitHub login
- **THEN** the control plane does not start, and names both users

#### Scenario: Issue gone

- **WHEN** an issue is deleted, locked or moved to another repository during its work
- **THEN** the work goes on, and nothing more is posted in it
