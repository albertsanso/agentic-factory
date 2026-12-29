# Spec Delta

## MODIFIED Requirements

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
