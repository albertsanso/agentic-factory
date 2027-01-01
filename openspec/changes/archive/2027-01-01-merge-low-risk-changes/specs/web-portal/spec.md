# Spec Delta

## ADDED Requirements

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
