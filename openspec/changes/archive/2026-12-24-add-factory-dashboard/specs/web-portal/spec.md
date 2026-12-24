# Spec Delta

## ADDED Requirements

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
