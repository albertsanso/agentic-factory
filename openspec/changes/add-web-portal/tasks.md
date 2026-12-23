# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. Each task updates the `AGENTS.md` of the modules it changes, and the README where it changes what people configure or call. Each group leaves `scripts/verify.sh all` green and can be merged alone: groups 1 and 2 are useful to scripts, and no group shows a page before its data exists.

## 1. What the API lacks

- [ ] 1.1 Add `WorkItem.allowedActions()` and let the guards of `answer`, `retry`, `cancel`, `pause` and `resume` use it. Verify in `WorkItemTest`, for every status and for work blocked in delivery, in review and before its first stage, that an action is listed exactly when calling its method succeeds.
- [ ] 1.2 Add requester, time of arrival, kind of work, rework rounds, clarifications, `actions` and `stages` to `GET /work-items/{id}`. Verify in handler tests the state of each stage while running, returned, awaiting approval, delivering, in review, done and cancelled, also for a workflow version whose file is gone; and in `FirstSliceTest` that a question and its answer stay readable after the work went on.
- [ ] 1.3 Add methods for many work items to `RunCosts` and to the API of governance for the tier. Verify against PostgreSQL that each uses one query for 100 work items, that the figures equal those of the single lookups, and that an item without runs, without an assessment or with an unknown price is told apart from zero.
- [ ] 1.4 Add `GET /work-items` with filters and pages, its access rule and the index it needs. Verify in `FirstSliceTest`:
  - each filter alone and combined, and several statuses at once;
  - no item is lost or repeated when work arrives between two pages, also with equal times of arrival;
  - an unknown status, a malformed `before` and a limit of 0 or 101 are refused with their reason;
  - each role of the table of access rules, and that the calls of services are refused.
- [ ] 1.5 Give `Gate` one method that returns the roles a person can decide for or the `GateRejection`, use it in `canDecide` and `requireDecidable`, and add `decidable` to the gate answers. Verify in `GateTest` that for every rejection the list, `decidable` and the decision agree, and in `PullRequestIT` that a gate is not listed to someone who committed to the branch.
- [ ] 1.6 Describe the list, the new fields and `decidable` in the README. Verify that `ReadmeChecksTest` passes.

## 2. Sign-in

- [ ] 2.1 Add `CredentialSource` to `asf-platform-web`, with the bearer token as its default. Verify that the tests of the three runtimes pass unchanged, and that the LLM gateway and execution refuse a request that has only a cookie.
- [ ] 2.2 Create `asf-platform-portal` with the schema `portal`, the session store and its credential source, and add it to the module table and the architecture rules. Verify against PostgreSQL that a session is found until its end and not after, that ended ones are deleted, and that no row holds a usable value.
- [ ] 2.3 Add `POST`, `GET` and `DELETE /session` with their access rules, and `ASF_PORTAL_SESSION`. Verify in `FirstSliceTest`:
  - an intent submitted with a session has the same requester as with the token, and so has its journal entry;
  - each role has the same rights with a session as with its token, for the whole table of access rules;
  - a changing call with the cookie but without `X-Asf-Portal` is refused and has no effect, and so is a sign-in without it;
  - an unknown token, a token of a service and a signed-out session are refused, and the log holds none of them;
  - the cookie is `HttpOnly` and `SameSite=Strict`, and `Secure` exactly with an `https` public address;
  - after a restart a session still works, and it does not once its user was removed or has a new token.
- [ ] 2.4 Serve `ASF_PORTAL_DIR` under `/portal` with the headers of the design. Verify with a small directory of test files: a deep link gets `index.html`, a missing asset 404, a path with `..` nothing outside the directory; the policy, `nosniff` and cache headers are set; without the setting the API works and `POST /session` is refused; a directory without `index.html` stops the start and names the setting.

## 3. The portal project

- [ ] 3.1 Create `portal/` with its build, type check, lint rules (no `dangerouslySetInnerHTML`, accessibility), unit tests, `AGENTS.md` with the conventions, and `npm run dev`. Ignore its output in Git. Verify that `npm ci --ignore-scripts` followed by each script passes on a clean checkout, and that the built page loads nothing from another origin.
- [ ] 3.2 Add the client of the API with its types, the examples and `PortalExamplesTest`. Verify that the test fails when a field of a response record is renamed, added or removed.
- [ ] 3.3 Add the shell: login screen, navigation with the number of open gates, name and role, sign-out, and polling. Verify in unit tests:
  - a deep link leads through the login screen to its page, and only to addresses of the portal;
  - a 401 while a text is being written asks for a new sign-in and keeps the text;
  - a hidden tab does not poll, and a failed poll keeps the page and says since when it is out of date;
  - the token is in neither storage of the browser after signing in.
- [ ] 3.4 Add the components for status, missing values, untrusted text and problems of the API. Verify that every status of `WorkItemStatus` has words and a colour, that amber is used only for the three that wait for a person, that an unknown status is shown by its name, and that scripts, image tags and bidirectional and zero-width characters come out as visible text.
- [ ] 3.5 Add the part `portal` to `scripts/verify.sh` with `PortalIT` (sign in, wrong token, sign out), and Node and the browser to the preparation of CI. Verify that `verify.sh --list` names it, that CI runs it as a job of its own, that `./mvnw verify` passes on a machine without Node, and that the part fails with a clear message there.

## 4. Work items

- [ ] 4.1 Add the list with filters in its address, and further pages. Verify in unit tests a blocked item with its reason, an item without tier or complete cost, an empty result, and a reload that keeps filter and page.
- [ ] 4.2 Add the page of a work item: stages, reason of a block first, runs with cost and budget, gates with decisions, questions and answers, reports, verifications, and the chain to the merge. Verify in unit tests with the examples: running, returned, blocked, awaiting approval, in review, done with and without pull request, cancelled, and a review of a pull request; that a stage without exit criteria is not shown as passed; and that an auditor sees no action.
- [ ] 4.3 Add submitting an intent and the five actions. Verify in unit tests that pressing twice sends one request, that cancelling asks first, that a 409 shows its message and the new state, and that a block by a finding or a budget names the API call and who may make it.
- [ ] 4.4 Extend `PortalIT`: a requester submits an intent, answers the question of the blocked work and sees the next stage finish, all without a reload.

## 5. Approvals

- [ ] 5.1 Add the diff. Verify in unit tests with patches made by Git: added, deleted, renamed, binary and mode-only files, paths with spaces and quotes, a file without a final newline, bytes that are not UTF-8, a file of 501 lines, 60 files, and a 20 MB change, which must leave the page usable. The list of files must always be complete.
- [ ] 5.2 Add the list of approvals and the page of a gate. Verify in unit tests:
  - no button before the change is shown, with another digest, or with a patch that cannot be parsed;
  - the decision sends the digest that came with the shown change;
  - a missing comment sends nothing and moves the focus to the field;
  - each `GateRejection` is shown in place of the buttons, and the second missing role is named;
  - polling keeps the open files, the scroll position and the comment.
- [ ] 5.3 Link pull requests to `/portal/work-items/{id}` when the portal is served. Verify in `PullRequestDescriptionTest` both forms, and none without `ASF_PUBLIC_URL`.
- [ ] 5.4 Extend `PortalIT`: a change of tier 3 is approved by two people in two browsers, the gate leaves the list of both without a reload, and requested changes return the work with the comment. Decide one gate with the keyboard only, run axe on every page without a violation, and repeat the decision at a width of 360 pixels.

## 6. Shipping

- [ ] 6.1 Build the portal in `deploy/build.sh` and put it into the image of the control plane. Verify in `UpgradeIT` that the deployed factory serves the login page, that a session started before a restart still works after it, and that no other image holds the files.
- [ ] 6.2 Describe the portal in the README (opening it, signing in, what still needs the API, TLS and `ASF_PUBLIC_URL`, `ASF_PORTAL_DIR`, `ASF_PORTAL_SESSION`, development), and update "First slice" and the statements on sign-in and screens in `docs/requirements/project-structure-and-modules.md`, the "Exists today" rows in `docs/requirements/portal-screens.md`, and the root `AGENTS.md`. Verify that `ReadmeChecksTest` passes and that every variable and endpoint named exists.

## 7. Final check

- [ ] 7.1 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
- [ ] 7.2 **(owner)** Use the portal for a real work item from the intent to the merge, and once with a screen reader. Verify that no step needed the API, and note what did.

## Workflow follow-up

- Archive the change after review, and run `python3 openspec/roadmap.py`.
