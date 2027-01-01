# web-portal Specification

## Purpose

Makes the factory usable for people who do not work with its API.

## Requirements

### Requirement: People sign in to the portal

The portal SHALL show nothing of the factory before a user signed in with their user name and password on a login screen, and SHALL let them sign out on every page.

#### Scenario: Link to a page

- **WHEN** a person who is not signed in opens the link to a work item
- **THEN** they see the login screen and, after signing in, that work item

#### Scenario: Wrong name or password

- **WHEN** a person enters an unknown user name or a wrong password
- **THEN** the login screen says that one of the two is wrong, and not which

#### Scenario: Wrong token

- **WHEN** a person enters an API token in place of their password
- **THEN** the login screen says the same as for a wrong password

#### Scenario: Too many attempts

- **WHEN** a person has entered wrong passwords several times
- **THEN** the login screen says when they can try again

#### Scenario: Session ends while working

- **WHEN** the session has ended and the user sends an answer
- **THEN** they are asked to sign in again, and the text that they wrote is not lost

### Requirement: Users see what they may do

The portal SHALL offer a user only the actions that their role allows, and SHALL show the name and role under which they are signed in.

#### Scenario: Auditor

- **WHEN** an auditor opens a blocked work item
- **THEN** they see everything about it that a requester sees, and no action

### Requirement: Work items can be found

The portal SHALL list the work items, newest first, with their project, status, stage, tier and cost, and SHALL filter them by project, repository, stage and status. A filtered list SHALL have an address that can be shared.

#### Scenario: Blocked work

- **WHEN** a user filters by blocked work items
- **THEN** each result shows why it is blocked

#### Scenario: Many work items

- **WHEN** there are more work items than fit on a page, and new ones arrive while a user moves on through them
- **THEN** no work item is left out or shown twice

#### Scenario: Project that the user does not see

- **WHEN** a requester opens the shared address of a list that is filtered by a project of others
- **THEN** the list is empty, and nothing says that the project exists

### Requirement: Work items show their position

The portal SHALL show for a work item the finished, current and upcoming stages of its own workflow version, its gates with the decisions taken, and its runs.

#### Scenario: Different workflow

- **WHEN** a work item runs a workflow without a security stage
- **THEN** that stage is not shown

#### Scenario: Work returned

- **WHEN** the review stage sent work back to the first stage
- **THEN** the first stage is the current one, the later ones are upcoming again, and the number of rounds is shown

#### Scenario: Gate depends on the tier

- **WHEN** a stage ahead has a gate that needs approval only from tier 2
- **THEN** the page says from which tier each role must approve

#### Scenario: Blocked work item

- **WHEN** a work item is blocked
- **THEN** the reason and the possible actions are shown first

### Requirement: Progress is visible

The portal SHALL show the reports, verifications, changes and cost of a work item, and SHALL update open pages without a reload.

#### Scenario: Running work item

- **WHEN** a stage finishes while the page is open
- **THEN** the page shows the result within 10 seconds without being reloaded

#### Scenario: Factory cannot be reached

- **WHEN** the control plane does not answer while a page is open
- **THEN** the page keeps what it showed and says since when it is out of date

### Requirement: Work items show what they deliver

The portal SHALL show the chain from the intent to its change, the verifications of the change, the pull request and its merge, as far as it exists. For a review of a pull request it SHALL show that pull request and the review posted on it instead, and for a diagnosis the failed commit with its checks, the diagnosis marked as written by an agent, and the comment.

#### Scenario: Not merged yet

- **WHEN** the pull request of a work item is open
- **THEN** the chain links to it and shows the merge as outstanding

#### Scenario: Repository without pull requests

- **WHEN** a work item of a repository without pull requests is done
- **THEN** the chain ends with the change, which can be downloaded, and shows nothing as outstanding

#### Scenario: From the pull request

- **WHEN** the portal is served and somebody follows the link to the factory in a pull request
- **THEN** they reach the page of its work item

#### Scenario: Diagnosis of a failed build

- **WHEN** a person opens the work item of a diagnosis that was posted
- **THEN** they see the commit, the failed checks, the cause with its evidence, and a link to the comment

### Requirement: Work can be started and continued

The portal SHALL let a user submit an intent, and answer, retry, pause, resume or cancel a work item, if their role and the state of the work item allow it.

#### Scenario: Submit an intent

- **WHEN** a requester chooses a repository, describes the work and submits it
- **THEN** one work item starts under their name, also when they press the button twice, and its page opens

#### Scenario: Answer a question

- **WHEN** a user answers the question of a blocked work item
- **THEN** the work item continues, and the question and answer stay visible

#### Scenario: Cancel

- **WHEN** a user cancels a work item
- **THEN** the portal says what will be lost and asks for confirmation first

#### Scenario: State changed meanwhile

- **WHEN** a user retries a work item that somebody else has just cancelled
- **THEN** the portal says that it was cancelled, and shows its current state

### Requirement: Open decisions are in one place

The portal SHALL list the open gates that the user may decide, with the work item, repository, stage, tier and waiting time, and SHALL show their number on every page.

#### Scenario: Decided by someone else

- **WHEN** another approver decides a gate while the list is open
- **THEN** the gate leaves the list without a reload

#### Scenario: Nothing to decide

- **WHEN** no gate waits for the user
- **THEN** the list says so

### Requirement: Decisions are informed

The portal SHALL show the change, the evidence, all open findings and the risk tier with its reasons next to the decision at a gate. It SHALL allow a decision only about the change that it shows.

#### Scenario: Review

- **WHEN** an approver opens a gate
- **THEN** the difference to the commit that the work started from and all open findings are visible before the decision

#### Scenario: Change cannot be shown

- **WHEN** the change of the gate cannot be loaded, or differs from the one that the gate is about
- **THEN** the portal says so and offers no decision

#### Scenario: Large change

- **WHEN** a change has a file that is too large to show at once
- **THEN** the file is listed with its size and can be opened, and no file is left out without saying so

### Requirement: Decisions are deliberate

The portal SHALL name the effect of a decision before it is sent, and SHALL require a comment when changes are requested.

#### Scenario: Request without a comment

- **WHEN** a user requests changes without a comment
- **THEN** nothing is sent, and the missing comment is pointed out

#### Scenario: One of two approvals

- **WHEN** an approver opens a gate that needs a second role as well
- **THEN** the portal says that the work goes on only after the other approval

#### Scenario: User may not decide

- **WHEN** a user opens a gate that the separation of duties forbids them to decide
- **THEN** the reason is shown in place of the decision buttons

### Requirement: Agent content is displayed safely

The portal SHALL display content written by agents or taken from repositories without executing it or loading anything that it names, SHALL mark the words of agents as such, and SHALL make characters visible that change how text is read.

#### Scenario: Script in a report

- **WHEN** a report contains a script
- **THEN** it is shown as text

#### Scenario: Image in a report

- **WHEN** a report names an image on another server
- **THEN** the browser sends no request to that server

#### Scenario: Hidden characters in a change

- **WHEN** a changed line holds characters that reverse the direction of text or have no width
- **THEN** the difference shows them as visible marks

### Requirement: Missing data is named

The portal SHALL say when a figure or section has no data, and SHALL NOT show it as zero or as passed.

#### Scenario: Cost unknown

- **WHEN** a model call of a work item had no known price
- **THEN** the cost is shown as incomplete

#### Scenario: No assessment yet

- **WHEN** the risk of a work item has not been assessed
- **THEN** its tier is shown as not assessed

#### Scenario: Stage was not verified

- **WHEN** a stage has no exit criteria
- **THEN** the page says that nothing was checked, not that the checks passed

### Requirement: Status is understandable for everyone

The portal SHALL state every status in words in addition to colour, use one colour only for what waits for a person, and work with a keyboard, with a screen reader and on narrow screens.

#### Scenario: Keyboard only

- **WHEN** a user decides a gate without a mouse
- **THEN** every step is reachable, and the focus is visible

#### Scenario: Narrow screen

- **WHEN** a user opens a gate on a screen 360 pixels wide
- **THEN** they can read the evidence and decide, and only the difference scrolls sideways

#### Scenario: Update while reading

- **WHEN** a page updates by itself
- **THEN** the focus, the scroll position and text being written stay as they are

### Requirement: The factory works without the portal

The control plane SHALL run without the files of the portal, and SHALL say at the start whether it serves the portal.

#### Scenario: No portal

- **WHEN** the control plane starts without the files of the portal
- **THEN** the API works as before, and no session can be started

### Requirement: Specifications are decided in the portal

The portal SHALL show at a gate about a specification the intent, the specification with its criteria and assumptions, and what changed since the version before, in place of a change and its findings. It SHALL allow a decision only about the version that it shows.

#### Scenario: First version

- **WHEN** the requester opens the gate about the specification of their intent
- **THEN** they see their own words next to the summary, the criteria and the assumptions, and can approve or ask for changes

#### Scenario: Next version

- **WHEN** the requester opens the gate about a second version
- **THEN** they see their earlier comment and which criteria were added, changed or removed

#### Scenario: Specification cannot be shown

- **WHEN** the specification cannot be loaded, or is not the version that the gate is about
- **THEN** the portal says so and offers no decision

### Requirement: Work items show their specification

The portal SHALL show the latest specification of a work item, whether it was approved, and for each criterion the tests that cover it, marked as the words of agents.

#### Scenario: Not tested yet

- **WHEN** the Tester has not finished yet
- **THEN** the criteria are shown as not tested yet, and not as uncovered or passed

#### Scenario: Workflow without a specification

- **WHEN** the workflow of a work item has no specification stage
- **THEN** the page shows no section for a specification

### Requirement: The page of a work item shows its tasks

The portal SHALL show the tasks of a work item in the order of the plan, each with its state, what it waits for, its criteria and its runs. It SHALL show no such section for work without a plan.

#### Scenario: Tasks in progress

- **WHEN** a person opens a work item with tasks that wait, run and are done
- **THEN** each state is shown in words, and a waiting task names the tasks it waits for

#### Scenario: Blocked task before the work item is blocked

- **WHEN** one task is blocked while others still run
- **THEN** the page shows the task as blocked with its reason, and says that the work can be answered once the others have ended

#### Scenario: Plan cannot be loaded

- **WHEN** the tasks cannot be loaded
- **THEN** the section says so, and the rest of the page is shown

### Requirement: Requirements are managed in the portal

The portal SHALL show the backlog of a project in its order and each requirement with its versions, criteria with their coverage, work items and pull requests, and SHALL let those who may do so write, change, prioritise, split and start requirements.

#### Scenario: Change with effect on running work

- **WHEN** a person writes a new version of a requirement that has running work
- **THEN** the portal says which work items keep the old version before it is saved

#### Scenario: Auditor

- **WHEN** an auditor opens the backlog
- **THEN** they see it without any action

### Requirement: Iterations are planned in the portal

The portal SHALL show an iteration with its goal, its capacity and how much of it is used, the backlog next to the committed scope, and the reason of each deferral. It SHALL say in words what the colour of a bar means.

#### Scenario: Agent plans

- **WHEN** a person asks for a proposal
- **THEN** the page says that an agent plans, stays usable, and shows the result without a reload

#### Scenario: Scope over the capacity

- **WHEN** a person adds a requirement that does not fit
- **THEN** it is added, the excess is named, and the scope cannot be submitted until it fits

### Requirement: Decisions about scopes are with the others

The portal SHALL list the scopes, and changes of a scope, that the user may approve with the other open decisions, and SHALL include them in the number that it shows on every page. It SHALL allow a decision only about the scope that it shows.

#### Scenario: Scope changed while it was read

- **WHEN** the scope changes while an approver reads it
- **THEN** their approval is refused, and the portal shows the new scope

### Requirement: Iterations are closed in the portal

The portal SHALL show the report of an iteration in review, SHALL ask for a decision about each unfinished requirement, and SHALL name the work items that a decision cancels before it is sent.

#### Scenario: Requirement with an open pull request

- **WHEN** a person returns a requirement whose work item has an open pull request
- **THEN** the portal says that this pull request will be closed

### Requirement: The dashboard is the first page

The portal SHALL open with the dashboard after signing in without another address, and SHALL show there the key figures, the open work by stage, what the user can act on, the newest open work items and the active iterations.

#### Scenario: Nothing needs the user

- **WHEN** no gate, scope or blocked work item waits for the user
- **THEN** the dashboard says so

#### Scenario: Longest waiting first

- **WHEN** a gate, a scope and a blocked work item wait for the user
- **THEN** they are in one list, the longest waiting first, each named by what the user is to do and linked to where they do it

#### Scenario: New factory

- **WHEN** there is no work yet
- **THEN** the dashboard says so and leads to the form for intents, and shows no figure as zero

#### Scenario: One part fails

- **WHEN** the figures cannot be loaded
- **THEN** the dashboard says so in their place and shows the other parts

### Requirement: Figures can be read and followed

The portal SHALL let the user choose the period and projects of the figures, SHALL keep the choice in an address that can be shared, and SHALL say in words what each figure measures, when it was calculated, and whether its change is better or worse.

#### Scenario: Shared address

- **WHEN** a user opens the address of a colleague who may see more projects
- **THEN** they see the same period, calculated from the projects that they may see

#### Scenario: Behind a figure

- **WHEN** a user follows a figure or a count
- **THEN** the work items that it counts are listed, and each leads to its page

### Requirement: People sign in the portal

The portal SHALL ask for the password when an approval must be signed, SHALL say before it is sent what is signed and that name and time are recorded, and SHALL mark signed approvals wherever it shows decisions. It SHALL NOT keep the password.

#### Scenario: Signing a change

- **WHEN** a code owner approves a change at a gate that needs signatures
- **THEN** the button says that they sign, the password is asked for, and the gate shows the signature with name, role and time

#### Scenario: Wrong password

- **WHEN** the password is wrong
- **THEN** the portal says so, nothing is decided, and a comment that was written stays

#### Scenario: Content changed meanwhile

- **WHEN** what is signed changes while the person enters their password
- **THEN** the signature is refused, and the portal shows the new content

### Requirement: Releases are managed in the portal

The portal SHALL list the releases of a project and show each with its commits, work items, changes from outside, criteria with their tests or statements, builds, notes, decisions, tags and deployments. It SHALL let those who may do so prepare, edit, submit and cancel a release, and SHALL show first what still holds the sign-off.

#### Scenario: Something is open

- **WHEN** a criterion has no test and one change from outside is not explained
- **THEN** both are named at the top with what can be done, and the release cannot be submitted

#### Scenario: Draft of the notes

- **WHEN** the agent has finished a draft and a person has edited the notes meanwhile
- **THEN** the draft is shown next to the text, marked as written by an agent, and replaces it only when the person takes it

#### Scenario: Auditor

- **WHEN** an auditor opens a release with an audit pack
- **THEN** they can download the pack and can change nothing

### Requirement: Decisions about releases are with the others

The portal SHALL list the releases that the user can decide with the other open decisions, and SHALL include them in the number that it shows on every page. It SHALL show statements of people and changes from outside before the decision, and SHALL allow a decision only about the content that it shows.

#### Scenario: Sign-off

- **WHEN** a QA lead opens a release that waits for them
- **THEN** they see the traceability matrix, the statements, the changes from outside and the notes before the button to sign

### Requirement: Work items show their release

The page of a work item SHALL show the release that holds it and where it was deployed, and SHALL say when a merged work item of a project with releases is in none yet.

#### Scenario: In production

- **WHEN** the release of a work item reached production
- **THEN** its page shows the version, the environment and the time

#### Scenario: Project without releases

- **WHEN** the project has no releases
- **THEN** the page says nothing about them

### Requirement: Campaigns are managed in the portal

The system SHALL let operators describe a campaign, follow its search, choose repositories and pilot, start, stop, resume and end it, and leave out waiting repositories. Auditors SHALL see the same without the actions, and requesters no entry for it.

#### Scenario: Before the start

- **WHEN** an operator is about to start a campaign
- **THEN** the page names the number of repositories, the pilot, the limits, those that need a specification of their own, and that starting approves the brief

#### Scenario: Follow a campaign

- **WHEN** an operator opens a running campaign
- **THEN** repositories that need a person come first, each with its state, its pull request and a link to its work item

#### Scenario: Stopped campaign

- **WHEN** a campaign has stopped
- **THEN** its page says why, and what resuming will do, before the operator resumes it

#### Scenario: Requester

- **WHEN** a requester signs in
- **THEN** the navigation shows no campaigns

### Requirement: Work items show their issue

The portal SHALL show, for a work item from an issue, a link to that issue, and the text that the work started with.

#### Scenario: From an issue

- **WHEN** a person opens a work item that an issue started
- **THEN** they see the number of the issue with a link, and the text as it was taken

#### Scenario: Other work

- **WHEN** a person opens a work item from the portal
- **THEN** no issue is mentioned

### Requirement: Automatic merging is controlled in the portal

The portal SHALL show operators, auditors and security approvers whether automatic merging is running or stopped, and SHALL let those who may stop it do so from every page in at most two steps. It SHALL offer the setting of a project in its setup and on its page, and say what it means before it is saved.

#### Scenario: Stop

- **WHEN** an operator stops automatic merging and confirms it
- **THEN** every page shows that it is stopped, since when and by whom

#### Scenario: Lifting

- **WHEN** an operator without the approver role `security` looks at the stop
- **THEN** the portal offers no way to lift it, and says who can

#### Scenario: Allowing tier 1

- **WHEN** an operator allows tier 1 in a project
- **THEN** the portal says which changes would merge without a person, which repositories cannot take part and why

### Requirement: Work items show how they are merged

The portal SHALL show for an open pull request whether the factory will merge it, what it waits for, or why a person has to, and for a merged one whether a person or the factory merged it.

#### Scenario: Waits for a person

- **WHEN** the factory may not merge a pull request
- **THEN** its work item shows each reason in words

#### Scenario: Merged by the factory

- **WHEN** the factory merged the pull request
- **THEN** the work item shows that, with the tier and the checks that it rested on, and its review if it was drawn

### Requirement: Merged changes are reviewed in the portal

The portal SHALL list the reviews that the user can give with their other decisions. The page of a review SHALL show the merged change with its specification, findings and checks, and SHALL say that the change is merged already and that the decision reverts nothing.

#### Scenario: Defect

- **WHEN** a person says that there is a defect and describes none
- **THEN** the portal asks for the description and sends nothing

#### Scenario: Decided meanwhile

- **WHEN** somebody else decided while the page was open
- **THEN** the portal shows that decision, and not that of the user
