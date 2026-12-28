# Tasks

## 1. Try Slack

- [ ] 1.1 **(owner)** Create a Slack app in a test workspace (Socket Mode, interactivity, `chat:write`, `connections:write`) and store both tokens in files
- [ ] 1.2 Try decisions 4 and 5 with a throwaway program: message to a member ID, button, dialog, "Being recorded" and `views.update`, `chat.update`, a forced reconnect (`debug_reconnects`). Write what differs into design.md before going on

## 2. Governance decides for others

- [ ] 2.1 Add `GateDecisions` to `asf-governance-api`, with its result types
- [ ] 2.2 Add the use cases: a gate for others, who of given users can decide it, and deciding with access to the project checked first
- [ ] 2.3 Serve it in `asf-governance-adapter-api` and register the handlers in `BusConfiguration`
- [ ] 2.4 Test: requester, author of a commit, unknown login, role missing, two roles, access lost, other digest, closed gate; and that the answers equal those of `GET /gates` for the same people

## 3. Channels

- [ ] 3.1 Create `asf-channels` with `-core`, `-persistence` and `-adapter-slack`, in the parent POM, the architecture tests and the Enforcer rule, each with an `AGENTS.md`
- [ ] 3.2 Write `Notice` and `Message` with their states, reminders and what is over, with unit tests on a fixed clock
- [ ] 3.3 Write the use cases: record a notice, claim, bring one in line, open a decision, decide; with the ports `Chat`, `Contacts` and `NoticeRepository`
- [ ] 3.4 Write `NoticeText`, with tests for length, markup, and that neither a blocked reason nor a comment can get in
- [ ] 3.5 Write the schema `channels` and its repository, and add it to `PlatformConfiguration`; test repeated events and the lease with PostgreSQL

## 4. Slack

- [ ] 4.1 Write the HTTP client with the mapping of 429, transient and permanent failures, and no token in any message or log
- [ ] 4.2 Write the Socket Mode connection: acknowledging, replacing on `disconnect`, growing delays, stopping with the process
- [ ] 4.3 Write messages, dialogs and their changes, and the check of the workspace
- [ ] 4.4 Test the adapter against a fake Slack on this machine (HTTP and WebSocket): repeated envelopes, a connection that breaks, an unknown account, another workspace

## 5. Control plane

- [ ] 5.1 Read `slack` in `ApiUsers`, unique and checked, and implement `Contacts`
- [ ] 5.2 Add `ChannelsConfiguration`: token files, the checks of decision 8, and nothing at all without them; test the starts that must fail
- [ ] 5.3 Add the subscriptions of decision 1 and `NotificationSweep` on threads of its own
- [ ] 5.4 Add the metrics to `FactoryMetrics`
- [ ] 5.5 Add `--slack` to `scripts/identities.sh`, and the settings and token files to `deploy/`; check that the containers of the control plane reach Slack

## 6. End to end

- [ ] 6.1 Add `FakeSlack` to `asf-e2e-tests` and its settings to `Factory`
- [ ] 6.2 Write `NotificationsIT`: a specification approved in chat, a change with two people told and one deciding, a request for changes, a stranger refused, a blocked work item, a reminder and then the operators
- [ ] 6.3 In it, an outage of `FakeSlack` during which a gate is decided over the API, and a restart that sends nothing twice
- [ ] 6.4 Search everything that `FakeSlack` received for the question of the agent, file content and tokens
- [ ] 6.5 Extend `UpgradeIT` to the new schema if its way back needs it

## 7. Documentation

- [ ] 7.1 README: setting up the Slack app, the users, what is sent to Slack, what a Slack account can do, reminders, the variables, and going back; correct "nothing sends a message yet" under budgets
- [ ] 7.2 Update `AGENTS.md` at the root and of governance, the control plane, end-to-end tests and deployment, and the "First slice" section and channels lines of `project-structure-and-modules.md`
- [ ] 7.3 Run `scripts/verify.sh all` and `openspec validate add-chat-notifications --strict`
- [ ] 7.4 **(owner)** Approve one real gate from Slack in the test workspace
