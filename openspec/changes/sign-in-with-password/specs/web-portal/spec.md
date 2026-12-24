# Spec Delta

## MODIFIED Requirements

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
