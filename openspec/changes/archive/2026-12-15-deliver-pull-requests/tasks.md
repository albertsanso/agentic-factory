# Tasks

Before changing a module, read the `java-ddd-toolkit` skill and the module's `AGENTS.md`. Each task updates the `AGENTS.md` of the modules it changes. It also updates the README where it changes what people configure or call.

Delivery only happens for repositories with `github`. The existing tests configure none, so they keep passing throughout.

## 1. Work items wait for delivery

- [x] 1.1 Add `DELIVERING`, `awaitDelivery`, `DeliveryRequested` and the retry of a failed delivery to `WorkItem` and `WorkItemApi`, and `delivering` to `WorkItemView`. Verify in `WorkItemTest`:
  - each scenario of the `work-item-recovery` delta;
  - `awaitDelivery` for another run, after a cancel, or a second time changes nothing and records nothing;
  - `complete` and `block` after `DELIVERING` respect `after`.
- [x] 1.2 Return 409 for pause and answer in `DELIVERING` from `asf-work-management-rest-api`, and show `delivering` in the work item. Verify in `FirstSliceTest` over HTTP that the problem detail names the status.
- [x] 1.3 Add `GateRecords` (latest assessment with reasons, decided gates with decisions) to `asf-governance-api` with its query, handler and adapter in `asf-governance-adapter-api`. Verify in `FirstSliceTest`:
  - it returns what `GET /work-items/{id}/risk` and `GET /work-items/{id}/gates` return;
  - it returns nothing for work without gates.

## 2. Change sets

- [x] 2.1 Create `asf-change-delivery-api` and `asf-change-delivery-core`, and add them to the POMs, the Enforcer rule and both `AGENTS.md` files. Include:
  - `ChangeSet` with its statuses;
  - the ports `SourceHost` and `Workspace`, and `DeliveryRefused`;
  - the handler of `DeliveryRequested`, in the order of the design;
  - `withdraw` and `find`;
  - the events `PullRequestOpened` and `DeliveryFailed`.

  Verify with unit tests on fake ports:
  - one `ChangeSet` per work item, and a repeated request records the outcome again without pushing;
  - an empty patch;
  - a digest that differs;
  - a cancelled work item, and a cancel between push and opening, which closes the pull request and deletes the branch;
  - `DeliveryRefused` blocks and any other exception is thrown;
  - a retry after `FAILED`.
- [x] 2.2 Write the description of the pull request in `asf-change-delivery-core`. Verify with unit tests:
  - title from the first line, cut at 72 characters;
  - sections in the order of the design, and reports under their agent role;
  - `@name`, `#123` and `Fixes #12` in reports end up in code spans, but not in the intent;
  - the body is cut at 65,536 characters with a note;
  - the link only with `ASF_PUBLIC_URL`;
  - the commit message has no agent text.
- [x] 2.3 Store change sets in `asf-change-delivery-persistence` (schema `change_delivery`, `V1`, unique work item), with the row locked while it changes, and publish both events. Add the schema to `PlatformConfiguration`. Verify in `FirstSliceTest`:
  - two simultaneous requests for one work item push once;
  - the events reach the outbox in the same transaction as the status.

## 3. GitHub

- [x] 3.1 Create `asf-change-delivery-adapter-github` with `GitWorkspace`, which builds the commit and pushes as in the design. Verify against local bare repositories with patches made with the options of `SandboxService`:
  - added, deleted, binary and empty files, changed modes, symbolic links, and paths with spaces and non-ASCII characters;
  - two runs give the same commit ID;
  - only `refs/heads/asf/<id>` changes;
  - a branch moved by someone is set back;
  - a patch that does not apply, or a base commit that is missing, throws `DeliveryRefused`;
  - the token reaches Git through the environment only, and no file of the workspace or `ps` shows it;
  - the workspace is deleted afterwards, also after a failure.
- [x] 3.2 Add `GitHubApp`, which signs the JWT with the JDK and creates installation tokens for one repository with the two permissions. Add `GitHubSourceHost`, which reads the default branch, adopts or opens the pull request, and closes it and deletes the branch. Verify against a local HTTP stub:
  - the JWT and token requests are what GitHub documents;
  - 401, 403, 404 and 422 throw `DeliveryRefused` with a reason without the token;
  - 5xx, time-outs and rate limits throw something else;
  - an existing pull request, open or closed, is adopted.

## 4. The control plane delivers

- [x] 4.1 Let the control plane import `config/repositories.yaml` (`ASF_REPOSITORIES_FILE`) and read `github` and `base`, with `ASF_GITHUB_APP_ID`, `ASF_GITHUB_APP_KEY_FILE`, `ASF_GITHUB_API_URL`, `ASF_GITHUB_URL` and `ASF_PUBLIC_URL`. Wire the context and its subscription to `DeliveryRequested`. Verify with a new test:
  - a malformed `github`, and a repository with `github` but a missing or unreadable App ID or key, stop the start with a message that names repository and setting;
  - a file without `github` needs no App;
  - the execution process still starts with the new keys.
- [x] 4.2 Let `DeliveryWorkflow` read `delivers` in a step and call `awaitDelivery` instead of `complete`. Add the workflows `delivered` and `deliveryFailed` with their subscriptions, withdraw the change set in `cancelled`, and set `dbos.application.version` to `"5"`. Verify:
  - in `DeliveryWorkflowTest`, a repeated workflow decides the same, and a repository without delivery completes as before;
  - in `WorkflowSerializationTest`, the new arguments survive DBOS.
- [x] 4.3 Add `GET /work-items/{id}/pull-request` in `asf-change-delivery-rest-api`, with its rule in `SecurityConfiguration`. Change the comment of `ChangesController`. Verify in `FirstSliceTest`, with a fake `SourceHost` and a real `GitWorkspace` on a local bare repository:
  - a work item under `simple@1.1.0` goes through approval to `DELIVERING` and `DONE` with the pull request shown;
  - a failed delivery blocks, and a retry delivers;
  - the endpoint returns 404 before delivery and refuses services;
  - a repository without `github` ends `DONE` without a pull request.

## 5. End to end

- [x] 5.1 Add `FakeGitHub` to `asf-e2e-tests`, with Git over `git http-backend`, the REST calls and token checks as in the design. Let `Factory` create the App key, start the fake, and configure one repository with `github`. Verify in `DeliveryIT` with real sandboxes:
  - an approved change opens one pull request whose branch holds exactly the downloaded patch on the base commit;
  - documentation without a gate is delivered too;
  - a token for another repository, or an expired one, is refused by the fake and blocks the work item;
  - a repository without `github` ends as before.
- [x] 5.2 Add a test that a run cannot find the App key, an installation token or the fake's address in the sandbox. Check that no log of the five processes contains a token. Put both in `ContainmentIT` or a new test there.
- [x] 5.3 Add to `RecoveryIT` a kill of the control plane between push and opening the pull request. Verify that after the restart there is one pull request and the work item is `DONE`.
- [x] 5.4 Let `SmokeRun` work with a repository without `github` as today, and verify that `SmokeRehearsalIT` passes. Do not run `SmokeIT`.

## 6. Documentation

- [x] 6.1 Add "Pull requests" to the README. Cover:
  - creating the GitHub App with exactly the two permissions, and installing it only on the listed repositories;
  - protecting the default branch and restricting the key file;
  - the keys of `config/repositories.yaml`, and the variables in "Configuration";
  - what people see in the pull request, `DELIVERING`, retry and cancel;
  - that nothing merges, and the upgrade and going back.

  Verify that every variable and endpoint in the README exists, and that no statement still says that work always ends with a patch.
- [x] 6.2 Correct the planning documents and update the root `AGENTS.md`:
  - "First slice" and the module tables in `docs/requirements/project-structure-and-modules.md`, including the sentence that `DONE` says that a change is approved;
  - the rows about pull requests and CI in `docs/requirements/portal-screens.md`.

  Verify with `grep -rn "Until \`deliver-pull-requests\`\|result is a patch"` that no document contradicts the change.

## 7. Final check

- [x] 7.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass.
- [x] 7.2 Start the previous release and leave one work item awaiting approval. Upgrade as the README describes, add `github` and approve the work item. Verify that it is delivered to the fake. Then go back as described, and verify that a new intent ends `DONE` with a patch.
- [x] 7.3 **(owner)** Create the GitHub App, install it on one real repository, and deliver one small intent with real Claude. Verify that the pull request, its description and its branch are as the README describes, and that the token has expired an hour later.

## Workflow follow-up

- Archive the change after the review, then plan `follow-pull-requests`.
