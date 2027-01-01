# Spec Delta

## ADDED Requirements

### Requirement: Work items show their issue

The portal SHALL show, for a work item from an issue, a link to that issue, and the text that the work started with.

#### Scenario: From an issue

- **WHEN** a person opens a work item that an issue started
- **THEN** they see the number of the issue with a link, and the text as it was taken

#### Scenario: Other work

- **WHEN** a person opens a work item from the portal
- **THEN** no issue is mentioned
