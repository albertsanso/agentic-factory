# Spec Delta

## RENAMED Requirements

- FROM: `### Requirement: Invalid rules are rejected`
- TO: `### Requirement: Invalid policies are rejected`

## MODIFIED Requirements

### Requirement: Changes get a risk tier

The system SHALL compute a tier from 0 to 3 from the collected changes each time a stage succeeds, by the rules of the active policy version. The tier of a change is the highest that any of its files or its size asks for.

#### Scenario: Protected files

- **WHEN** a change touches CI, policy or infrastructure files
- **THEN** its tier is 3

#### Scenario: Documentation only

- **WHEN** a change touches only documentation
- **THEN** its tier is 0

#### Scenario: Ordinary code

- **WHEN** a change touches a file that no rule matches
- **THEN** its tier is at least the default tier, which is 2 in the policy that ships with the system

#### Scenario: Mixed change

- **WHEN** a change touches documentation and one protected file
- **THEN** its tier is 3

#### Scenario: Several rules for one file

- **WHEN** a Markdown file holds instructions for agents and matches both the rule for documentation and one for protected files
- **THEN** the higher tier applies

#### Scenario: Large change

- **WHEN** a change has more changed lines than the rules allow for its tier
- **THEN** it gets at least the tier that the rules name for large changes

#### Scenario: Deleted and moved files

- **WHEN** a change deletes a protected file or moves it to another place
- **THEN** its tier is 3

#### Scenario: Nothing changed

- **WHEN** a work item has changed no file
- **THEN** its tier is 0

### Requirement: The tier is visible with its reasons

The system SHALL show the latest tier of a work item with the policy version, the rules that led to it and the files they matched. It SHALL keep the paths and the numbers of changed lines with an assessment, and not the changed lines themselves.

#### Scenario: Look up the risk

- **WHEN** a person asks for the risk of a work item whose change touches a CI file
- **THEN** the answer has tier 3, the policy version, the name of the rule and the path of the file

#### Scenario: Not yet assessed

- **WHEN** no stage of the work item has succeeded yet
- **THEN** the answer says that there is no assessment

#### Scenario: Assessment of an earlier release

- **WHEN** a person asks for the risk of a work item that any earlier release assessed
- **THEN** they get its tier and reasons

### Requirement: Invalid policies are rejected

The system SHALL NOT start with an invalid policy version, and SHALL name the file and the problem.

#### Scenario: Wrong rule

- **WHEN** a rule has an unknown setting, no paths, or a tier other than 0 to 3
- **THEN** the system does not start and names the rule

#### Scenario: Wrong approval

- **WHEN** a required approval names a malformed role, the role `requester`, or a tier other than 1 to 3
- **THEN** the system does not start and names the role

#### Scenario: Settings of an earlier release

- **WHEN** the system starts with the setting for the file of risk rules of an earlier release
- **THEN** it does not start, and says where the rules belong now

#### Scenario: Changed rules

- **WHEN** a new version with changed rules is published and activated
- **THEN** they apply to the next assessment, and tiers that were computed before stay
