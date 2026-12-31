# notifications Specification

## Purpose

Keeps work from waiting because no one knows that a decision is needed.

## Requirements

### Requirement: People are told when they are needed

The system SHALL send a direct message to each person who can decide a gate when it opens, to the requester when their work is blocked, and to the operators when a budget is used up. It SHALL tell only people who have access to the project of the work.

#### Scenario: Gate about a change

- **WHEN** a gate opens that needs a code owner
- **THEN** each code owner of the project gets one message, and neither the requester nor those who committed to the change do

#### Scenario: Gate about a specification

- **WHEN** a gate about a specification opens
- **THEN** its requester gets the message, and nobody else

#### Scenario: Approver added later

- **WHEN** a project names another approver while a gate waits for that role
- **THEN** that person gets a message too

#### Scenario: Work blocked

- **WHEN** a work item is blocked
- **THEN** its requester gets a message that says at which stage, with a link to the work item

#### Scenario: Blocked again

- **WHEN** a work item is blocked, goes on, and is blocked again later
- **THEN** its requester gets another message

#### Scenario: Budget used up

- **WHEN** a budget of a work item is used up
- **THEN** the operators get a message with the budget and what was spent

#### Scenario: Several tasks use up their budgets

- **WHEN** several runs of one work item use up their budgets before the work goes on
- **THEN** each operator gets one message about it

#### Scenario: Run without a work item

- **WHEN** a trial or a replay uses up its budget
- **THEN** nobody gets a message

#### Scenario: Requester without access

- **WHEN** the work of a person is blocked or has a result after they lost access to its project
- **THEN** they get no message about it

#### Scenario: Nobody can be reached

- **WHEN** a gate opens and nobody who can decide it has a chat account in the user configuration
- **THEN** the operators are told at once that it waits

### Requirement: Requesters are told the result

The system SHALL tell the requester when the pull request of their work opens, when their work is done, and when it ends because somebody else cancelled it or closed its pull request.

#### Scenario: Pull request opened

- **WHEN** the pull request of a work item opens
- **THEN** its requester gets a message with a link to it

#### Scenario: Pull request updated

- **WHEN** a round of rework updates the pull request
- **THEN** the requester gets no further message that it opened

#### Scenario: Own cancellation

- **WHEN** a requester cancels their own work item
- **THEN** they get no message about it

### Requirement: Open gates are followed up

The system SHALL remind those who can decide a gate once it has been open for a configured time, and SHALL tell the operators too once it has been open for twice that time. Each happens once for a gate.

#### Scenario: No reaction

- **WHEN** a gate stays open longer than its time limit
- **THEN** those who can decide it now get a reminder

#### Scenario: Still no reaction

- **WHEN** a gate stays open for twice the time limit
- **THEN** the operators are told, and those of them who cannot decide it get a link and no buttons

#### Scenario: Decided in time

- **WHEN** a gate is decided before its time limit
- **THEN** no reminder is sent

### Requirement: Decisions in chat are verified

The system SHALL apply the same identity, access and approval rules in chat as in the API, at the moment of the decision. It SHALL know a person only by the chat account that the user configuration names for them, in the configured workspace. A decision SHALL name the exact change that its message was about, and SHALL be recorded like one made over the API.

#### Scenario: Approval

- **WHEN** an approver presses the approve button and confirms
- **THEN** the gate records their approval of that change under their name in the factory

#### Scenario: Changes requested

- **WHEN** an approver requests changes with a comment
- **THEN** the work returns with that comment

#### Scenario: Unknown person

- **WHEN** a person who is not an approver presses the approve button
- **THEN** the decision is rejected

#### Scenario: Account that is not configured

- **WHEN** a chat account that no user has, or one of another workspace, presses a button
- **THEN** nothing about the work is shown, and nothing changes

#### Scenario: Auditor

- **WHEN** the user configuration names a chat account for an auditor
- **THEN** the factory does not start, and says which user it is about

#### Scenario: Access lost

- **WHEN** a person who lost access to the project after the message was sent decides
- **THEN** the decision is rejected as if the gate did not exist

#### Scenario: Gate already closed

- **WHEN** a person confirms an approval of a gate that somebody else has closed meanwhile
- **THEN** the decision is rejected with the reason

### Requirement: Approving shows what it rests on

The system SHALL ask for a confirmation before it records an approval in chat, and SHALL show with it the tier, the role, how many points of the evidence need attention, and the link to the change.

#### Scenario: Points that need attention

- **WHEN** an approver presses the approve button of a gate whose evidence has two points that need attention
- **THEN** the confirmation says so before they can approve

### Requirement: Messages reveal little

The system SHALL NOT include source code, secrets that it knows, or any text that an agent wrote in what it sends to the chat system. The only free text SHALL be the title of the work, shortened, as text without formatting or mentions. Work from a requirement SHALL be named by the number of the requirement and the ID of its part, and not by a title.

#### Scenario: Gate message

- **WHEN** a gate message is sent
- **THEN** it contains a summary and a link

#### Scenario: Question of an agent

- **WHEN** work is blocked with a question of an agent
- **THEN** the message says that the work is blocked, and holds neither the question nor the reason in the words of the agent

#### Scenario: Work from a requirement

- **WHEN** a message is about work whose title the Iteration Planner wrote
- **THEN** it names the requirement and the part, and does not hold that title

#### Scenario: Title with a mention

- **WHEN** the title of the work contains the markup of the chat system for a mention or a link
- **THEN** the message shows those characters, and nobody is mentioned

### Requirement: Messages follow the work

The system SHALL change a sent message once it no longer needs anybody: when its gate is closed, when its reader can no longer decide, or when the work is no longer blocked. The changed message SHALL offer no decision.

#### Scenario: Somebody else decided

- **WHEN** one of two people who were told about a gate decides it
- **THEN** the messages of both say how it was decided and by whom, and have no buttons

#### Scenario: Work cancelled

- **WHEN** a work item is cancelled while its gate is open
- **THEN** the messages about the gate say that no decision is needed

### Requirement: The factory works without the chat system

The system SHALL work as before when no chat system is configured or while it cannot be reached. It SHALL send what is still true once it can be reached again, and SHALL NOT delay any transition of the work.

#### Scenario: Not configured

- **WHEN** no chat system is configured
- **THEN** the factory starts, keeps no messages, and connects to nothing

#### Scenario: Outage

- **WHEN** the chat system is unreachable while a gate opens and is decided in the portal
- **THEN** the work goes on, and no message about that gate is sent afterwards

#### Scenario: Restart

- **WHEN** the factory restarts after a message was sent
- **THEN** the message is not sent again

### Requirement: People are told about a broken base branch

The system SHALL tell the author of the failed commit when the diagnosis of a broken base branch is posted, if the user configuration links their account on the platform and they have access to the project, and otherwise the operators. When such a diagnosis is blocked, it SHALL tell the operators, as it has no requester. The message SHALL hold nothing of the diagnosis or the log.

#### Scenario: Author is known

- **WHEN** the diagnosis of a commit is posted whose author is a user with a chat account
- **THEN** that person gets one message with the repository, the commit and a link to the comment, and the operators get none

#### Scenario: Author is unknown

- **WHEN** no user is linked to the author of the commit, or that user cannot be reached
- **THEN** the operators get the message

#### Scenario: Diagnosis blocked

- **WHEN** the work item of an automatic diagnosis is blocked
- **THEN** the operators are told, with a link to the work item

#### Scenario: Flaky build

- **WHEN** the failure of a watched branch was flaky
- **THEN** nobody gets a message

### Requirement: Approvers are told about releases

The system SHALL send a direct message to each person who can decide a release when it is submitted, and SHALL follow it up like an open gate. The message SHALL name the project and the version with a link, SHALL hold no text of the release, and SHALL offer no decision.

#### Scenario: Release submitted

- **WHEN** a release needs the release manager and the QA lead
- **THEN** each of them gets one message, and a person who made a statement for the release gets none

#### Scenario: Taken back

- **WHEN** a release is taken back or refused before everybody decided
- **THEN** the messages say that it no longer waits

### Requirement: Signed approvals are not given in chat

For a gate that needs signatures, the message SHALL have a link to the portal in place of the button to approve. An approval from chat SHALL be rejected. Changes can still be requested in chat.

#### Scenario: Gate with signatures

- **WHEN** a code owner gets the message about such a gate
- **THEN** it says that approving needs a signature in the portal, and offers to request changes

#### Scenario: Approval sent anyway

- **WHEN** an approval of such a gate arrives from chat
- **THEN** it is rejected with the reason, and the gate stays open
