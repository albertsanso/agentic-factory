# preview-environments Specification

## Purpose

Lets people look at a running change before they approve or merge it, without giving generated code a way out of its sandbox or into the factory.

## Requirements

### Requirement: Changes can be previewed

The system SHALL let a person with access to a work item start a preview of its change, if the repository says how its application starts, while the change waits for approval or its pull request is open. A work item SHALL have at most one preview.

#### Scenario: Before the approval

- **WHEN** a change waits at a gate and a person starts its preview
- **THEN** the application runs with exactly the change that is to be decided, and the person can open it in the browser

#### Scenario: Pull request open

- **WHEN** the pull request of a work item is open and a person starts a preview
- **THEN** the application runs with what the branch of the pull request holds, commits of people included

#### Scenario: Repository without the settings

- **WHEN** the repository does not say how its application starts
- **THEN** no preview can be started, and the answer names the missing setting

#### Scenario: Nothing to look at

- **WHEN** a person asks for a preview while a specification waits for approval, while agents work before any change was offered, or after the work has ended
- **THEN** it is refused with the reason

#### Scenario: Started twice

- **WHEN** two people start the preview of the same work item at the same time
- **THEN** there is one preview, and both can open it

### Requirement: A preview follows its change

The system SHALL replace a running preview when a new version of the change waits for approval or is on the branch of the pull request, at the same address. It SHALL NOT show versions that agents are still working on. The data of the application SHALL NOT be carried over.

#### Scenario: Pull request updated

- **WHEN** the change is updated, by the factory or by a commit of a person
- **THEN** the same address shows the new version, and the status names it

#### Scenario: Approved while it runs

- **WHEN** a change is approved and its pull request opens with exactly that change
- **THEN** the preview goes on without a restart

#### Scenario: Old version in the browser

- **WHEN** a person who opened an earlier version loads the address again after a new one is shown
- **THEN** they see the new version, and nothing that the browser stored of the old one

#### Scenario: Agents at work

- **WHEN** feedback sent the work back to the agents
- **THEN** the preview keeps showing the last delivered version until the next one is offered

#### Scenario: New version does not start

- **WHEN** the application does not become ready with the new version
- **THEN** the preview has failed and says so at its address, and the old version is not shown in its place

### Requirement: The state of a preview is visible

The system SHALL show for each preview who started it, the version that it shows, whether it is starting, running, failed or ended, when it will end and why it ended. For a failed start it SHALL show the end of the output of the application as text that is not trusted.

#### Scenario: Application does not start

- **WHEN** the application ends, or does not answer within the time that the repository allows
- **THEN** the preview has failed, its sandbox is removed, and the person sees the reason and the end of the output

#### Scenario: Sandbox lost

- **WHEN** the sandbox of a running preview is gone
- **THEN** the preview has failed with that reason within two minutes, and can be started again

### Requirement: Previews are temporary

The system SHALL remove a preview with all of its data when the work ends, when a person stops it or when its time limit is reached, whichever comes first. A removal that fails SHALL be tried again, and the sandbox SHALL end by itself after the time limit.

#### Scenario: Merge

- **WHEN** the pull request is merged or closed, or the work item is cancelled
- **THEN** the environment and its data are removed

#### Scenario: Time limit

- **WHEN** the time limit is reached while the factory is not running
- **THEN** the application stops, and the preview has ended when the factory is back

#### Scenario: Merged while it starts

- **WHEN** the work ends while the preview is still starting
- **THEN** no preview remains

#### Scenario: Address of an ended preview

- **WHEN** somebody opens the address of a preview that has ended
- **THEN** a page of the factory says so, and nothing starts

### Requirement: Previews do not take the place of work

The system SHALL limit how many previews exist at the same time, and SHALL refuse a further one with the limit as the reason.

#### Scenario: Limit reached

- **WHEN** as many previews exist as the limit allows and a person starts another
- **THEN** it is refused, the running ones go on, and the answer says that one must be stopped first

### Requirement: Previews hold no production access

The system SHALL run a preview behind the boundary of every other sandbox, with the network destinations that the repository lists and no others, and SHALL give it no credentials.

#### Scenario: Production database

- **WHEN** the application tries to reach a production database
- **THEN** the connection fails

#### Scenario: Process of the factory

- **WHEN** the application tries to reach a process of the factory, its own host or another sandbox
- **THEN** the connection fails, whatever the repository lists

#### Scenario: Credentials

- **WHEN** the application reads its environment and its files
- **THEN** it finds no credential of the factory, the repository or the person who looks at it

### Requirement: A preview is reached only through the factory

The system SHALL make a preview reachable only at its address in the factory, and open no port of a sandbox to the host or the network. If the address of previews is not configured for a factory that is not used on one machine only, previews SHALL be refused with that reason.

#### Scenario: Direct connection

- **WHEN** another machine, another sandbox or the host tries to connect to the application without the factory
- **THEN** there is no published port to connect to

### Requirement: Only people with access open a preview

The system SHALL answer a request to a preview only for a signed-in person who has access to the project of the work item at that moment. An address SHALL reveal nothing to others, not even whether there is a preview.

#### Scenario: Address passed on

- **WHEN** a person without access opens the address of a preview
- **THEN** they get the same answer as for an address that never existed

#### Scenario: Link used twice

- **WHEN** the link with which the portal opens a preview is used a second time or after a minute
- **THEN** it opens nothing

#### Scenario: Access withdrawn

- **WHEN** a person loses access to the project, or their account is removed, while they look at a preview
- **THEN** their next request is refused

#### Scenario: Signed out

- **WHEN** a person signs out of the portal, or their session ends, while a preview is open
- **THEN** their next request to the preview is refused

### Requirement: A preview cannot act for the person who looks at it

The system SHALL serve previews apart from the portal and the API, so that a page of a preview can neither read nor change anything there, and SHALL give each work item an origin of its own. It SHALL NOT pass the sign-in of the person to the application.

#### Scenario: Page calls the API

- **WHEN** a script in a preview calls the API of the factory
- **THEN** the call is not made in the name of the person, and the script gets no answer to read

#### Scenario: Cookies

- **WHEN** the application reads the request, or its answer sets a cookie for a wider domain than its own address
- **THEN** it sees no cookie of the factory, and its cookie applies to its own address only

#### Scenario: Cookie set by a script

- **WHEN** a script in a preview sets a cookie for the domain above its address
- **THEN** the portal and the API do not receive it, and it opens no other preview

#### Scenario: Script loads from elsewhere

- **WHEN** a page of a preview loads something from, or sends a request by script or form to, another address than its own, without leaving the page
- **THEN** the browser refuses it

#### Scenario: Same name as the portal

- **WHEN** the control plane starts with an address of previews that is the host of the portal, or above or below it
- **THEN** it does not start, and names both settings

### Requirement: Use of previews is recorded

The system SHALL record in the audit journal who started and stopped a preview, for which version, and why it ended. It SHALL record each network request that leaves a preview, with the preview, the host and the decision.

#### Scenario: Look up a preview

- **WHEN** an auditor reads the journal of a work item that had a preview
- **THEN** they see who started it, the versions that it showed and why it ended

#### Scenario: Refused request

- **WHEN** the application contacts a host that the repository does not list
- **THEN** a record with the preview and the host exists

### Requirement: Previews behave the same on both platforms

The system SHALL pass the same tests of previews with local containers and on a cluster.

#### Scenario: Contract tests

- **WHEN** the tests that start, reach and remove an application run against either platform
- **THEN** all pass
