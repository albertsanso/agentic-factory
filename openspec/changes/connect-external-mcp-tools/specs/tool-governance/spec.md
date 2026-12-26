# Spec Delta

## MODIFIED Requirements

### Requirement: Policy covers arguments

The system SHALL evaluate the role, the tool and its arguments before it executes a call, by rules that are part of each role's configuration. A rule on an argument that is a list or an object SHALL apply to every value within it. A rule that names an unknown tool, or an unknown argument of a built-in tool, SHALL stop the system from starting.

#### Scenario: Argument matches a rule

- **WHEN** an agent calls a tool with an argument that a rule of its role denies
- **THEN** the call is denied with a reason that names the rule, and nothing is executed

#### Scenario: Path written in another form

- **WHEN** a rule denies a path and an agent passes the same path with `./` or `..` segments
- **THEN** the call is denied

#### Scenario: Value inside a list

- **WHEN** a rule denies a value and an agent passes it as one entry of a list, or inside an object
- **THEN** the call is denied

#### Scenario: No rules

- **WHEN** a role has no argument rules
- **THEN** its calls are decided by its list of tools and its limit only
