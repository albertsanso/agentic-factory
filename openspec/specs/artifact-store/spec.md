# artifact-store Specification

## Purpose

Gives stages and people a dependable record of what each run produced.

## Requirements

### Requirement: Outputs are stored as artifacts

The system SHALL store each output of a run as an immutable artifact with type, version and producing run.

#### Scenario: Second round

- **WHEN** a stage runs a second time for the same work item
- **THEN** a new version is stored and the first stays available

### Requirement: Artifacts follow a schema

The system SHALL validate structured artifacts against the schema of their type before the workflow continues. For an artifact whose content is not structured, such as a change set, it SHALL validate the facts recorded with it instead, and store the content as it is.

#### Scenario: Invalid report

- **WHEN** an agent's report does not follow its schema
- **THEN** the agent gets a limited number of attempts to repair it, and then the work item is blocked

#### Scenario: Change set without its base commit

- **WHEN** a change set is to be stored without the commit that it applies to
- **THEN** it is refused, and nothing is stored

### Requirement: The content of a change set is fetched once per attempt

The system SHALL give a run grant a reference to its starting change set, not its content, and SHALL serve the content only to the tool gateway, for the attempt the run token belongs to.

#### Scenario: Later tool calls

- **WHEN** an agent calls a tool after its sandbox is open
- **THEN** the grant fetched for that call holds no change content

#### Scenario: Other attempt

- **WHEN** the tool gateway asks for the change set of an attempt other than the one its run token belongs to
- **THEN** the request is refused

### Requirement: Change sets are kept byte for byte

The system SHALL keep the patch of a change set exactly as Git wrote it, whatever the encoding of the files in it, from its collection or import to storage, the next stage, the download and the pull request.

#### Scenario: Legacy text file

- **WHEN** a run changes a text file in ISO 8859-1
- **THEN** the run succeeds, the next stage starts with a file of the same bytes, and the pull request holds the same bytes

#### Scenario: Commit by a person

- **WHEN** a person commits a text file that is not valid UTF-8 to the branch of a pull request, and the work item goes back for a rework round
- **THEN** the round starts from a file of the same bytes, and its commit changes nothing in that file that the round did not change

#### Scenario: Replacement character

- **WHEN** a run changes a valid UTF-8 file that holds the character U+FFFD
- **THEN** the change is collected like any other

#### Scenario: Download

- **WHEN** a user downloads the change of a work item that holds a file in ISO 8859-1
- **THEN** the downloaded patch, applied to its base commit, gives a file of the same bytes

#### Scenario: Risk tier

- **WHEN** a change holds text that is not valid UTF-8
- **THEN** its risk tier follows from the files it touches, and it does not count as unreadable for that reason

### Requirement: Existing change sets stay valid

The system SHALL keep reading change sets that were stored before they were kept byte for byte, and SHALL identify the same change by the same digest as before.

#### Scenario: Work item under way

- **WHEN** a work item whose latest change set was stored by the earlier release goes on after the upgrade
- **THEN** its next stage starts from that change set

#### Scenario: Approval given before the upgrade

- **WHEN** a change was approved before the upgrade and is delivered after it
- **THEN** the approval still names the change, and it is delivered without a new decision

### Requirement: The size of a change is limited by configuration

The system SHALL accept a change up to a configured number of bytes, 20 MB by default, and SHALL refuse a larger one with a reason that names the limit. It SHALL never store or deliver part of a change.

#### Scenario: Change over the old limit

- **WHEN** a run makes a change of 10 MB and no limit is configured
- **THEN** the change is stored whole and the next stage starts from it

#### Scenario: Run makes a change that is too large

- **WHEN** the change of a run is larger than the limit
- **THEN** the run fails with a reason that names the limit, no change set is stored, and the work item is blocked

#### Scenario: Branch that is too large

- **WHEN** the branch of a pull request differs from its base by more than the limit
- **THEN** it is not imported, and the reason names the limit

#### Scenario: Invalid limit

- **WHEN** a process that applies the limit starts with one that is not a size between 1 KB and 100 MB
- **THEN** it exits with an error that names the setting
