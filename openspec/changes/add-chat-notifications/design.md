# Design

## Context

See proposal.md for the motivation. What shapes the approach:

- `ApproveGateCommand` and `RequestGateChangesCommand` check the role, the requester, the authors and the digest. They do **not** check access to the project: that is `ProjectSeparation`, an interceptor for HTTP. Whatever decides in another way has to check it itself.
- `GateReader.showDecidable` says, for one person, whether they can decide a gate now, access included. There is no question the other way round, "who can decide".
- The outbox relay delivers one event at a time, inside a transaction, on one thread. A handler that calls Slack would hold up every transition.
- A withdrawn gate has no event of its own, and an approval that leaves another role missing has none either.
- Users are in `ASF_USERS_FILE`, read at startup; `github` is the precedent for an account elsewhere.
- Nothing of the factory is reachable from GitHub: the control plane polls. Slack should not need an open address either.

The owner decided on 2026-12-28: direct messages and no channels; every gate can be approved in chat; questions of agents are answered in the portal; a reminder goes to the same people, and then to the operators.

What is said here about Slack was read in its documentation on 2026-12-28, and not tried.

## Goals / Non-Goals

**Goals:**

- One place, governance, that says who may decide, for the API and for chat.
- Messages that correct themselves from the state of the work, whatever event was missed.
- No inbound address, and no new process.

**Non-Goals:**

- A second chat system. The port must not know Slack, but nothing is built for another.
- Exactly one message in every crash. Slack documents no way to repeat a post safely.

## Decisions

### 1. `asf-channels` keeps notices and brings messages in line with them

A `Notice` (aggregate) is one thing that people should know: `GATE`, `BLOCKED`, `BUDGET` or `RESULT`, with the ID of what it is about. A `Message` in it is what one person got: user, kind (first, reminder, operators), state, and where Slack keeps it.

```
outbox event --> handler: insert notice, idempotent --> schema "channels"
                                                              |
             NotificationSweep, every 5s, own threads, lease  v
   ask governance / work management what is true now --> compare with messages
                                                              |
                       send what is missing, change what is over, remind
```

Event handlers only insert a row. The sweep computes the rest from the present state, like `PreviewSweep`: who can decide now, whether the gate is open, whether the work is still blocked. This covers a gate that is withdrawn, an approver who is replaced and a gate that was decided during an outage, without an event for each.

| Notice | From event | To | Over when |
| --- | --- | --- | --- |
| `GATE` | `GateRequested` | those who can decide | the gate is not open |
| `BLOCKED` | `WorkItemBlocked` | requester | the work item is not blocked |
| `BUDGET` | `BudgetExceeded` | operators | the work item is not blocked, or after the block did not come within 10 minutes |
| `RESULT` | `PullRequestOpened` with a number, `WorkItemDone`, `PullRequestClosed`, `WorkItemActionTaken` with a cancellation by somebody else | requester | it was sent |

`BLOCKED`, `BUDGET` and `RESULT` are keyed by event ID, as work can be blocked twice; `GATE` by gate ID. A budget that is used up gives the requester `BLOCKED` and the operators `BUDGET`: only operators can raise it.

*Alternative:* sending in the event handler. Simple, but it blocks the relay for as long as Slack takes, and 20 failed attempts set the event aside.

### 2. Governance answers who can decide, and decides for channels

New `GateDecisions` in `asf-governance-api`, served by `asf-governance-adapter-api` through the buses:

- `find(gateId)`: work item, stage, subject, tier, digest, when it opened, status, decisions without comments, and the number of points that need attention.
- `deciders(gateId, users)`: which of these users can decide now, and for which roles. It uses `GateReader.showDecidable`, so there is no second set of rules.
- `approve(...)` and `requestChanges(...)`: check access first and answer `NOT_FOUND` without it, then push the commands that exist. The result is a value of the `api`, not an exception.

Access is checked inside governance, in a use case of its own and not in Slack's adapter, so that the next caller cannot forget it. `ProjectSeparation` stays for HTTP.

`asf-channels-core` uses the `api` of governance and work management only. Who the users are comes through its port `Contacts` (all users with a chat account, the operators, the user of an account), which the control plane implements from `ApiUsers`.

### 3. A chat account is an ID in the users file

`slack: U012AB3CD` in `ASF_USERS_FILE`, checked for its form and for being unique; `scripts/identities.sh add-user ... --slack <id>`. The adapter compares the workspace of each interaction with that of the bot token (`auth.test` when it connects).

It is a member ID, not an e-mail address: people can change the latter in Slack, and looking it up needs one more scope.

This makes a Slack account as good as an API token for deciding gates, and so whoever controls the workspace can decide in the name of its members. The README says so. Leaving `slack` out for a user keeps them out of chat; that is the way to keep, say, security approvers in the portal.

### 4. Socket Mode, with the JDK's own client

`asf-channels-adapter-slack` opens a WebSocket to Slack (`apps.connections.open`) and gets button presses and submitted dialogs over it. No address is exposed, and no signature has to be checked. The connection is replaced when Slack asks (every few hours, with about 10 seconds of notice at best) and with growing delays after a failure. An envelope can arrive twice; repeating a decision is refused by the gate, so nothing is kept about them.

It uses `java.net.http` (HTTP and WebSocket) and Jackson, as the GitHub adapter does. Four methods are needed: `chat.postMessage`, `chat.update`, `views.open`, `views.update`, besides `auth.test` and `apps.connections.open`.

*Alternatives:* HTTP callbacks need a public address and signatures. The Java SDK of Slack brings a WebSocket library and an HTTP client for six calls.

### 5. Pressing a button opens a dialog; the dialog decides

1. A button carries the gate ID and the digest. The adapter acknowledges, finds the user, asks governance, and opens a dialog within the 3 seconds that a `trigger_id` lives. It shows the title, the tier, how many points need attention and the link; with more than one role, a choice; for a request for changes, a required comment.
2. On submission the adapter answers at once with "Being recorded", so the 3 seconds that Slack gives never depend on the database. It then pushes the decision and shows the outcome with `views.update`: done, or the reason of the refusal in the words of `GateRejection`.
3. The sweep is woken and corrects the messages of all.

The digest comes from the message, so an approval counts for what the person was told about. An unknown account gets a dialog that says only that this account is not known to the factory.

The comment that a person types passes through Slack; the dialog says so. It is not repeated in any message.

### 6. What a message holds

Kind, title, repository, stage, tier, amounts of a budget, names of people who decided, links. The title is the first line of what the requester wrote, at most 150 characters, with `&`, `<` and `>` escaped, in a `plain_text` object, and link previews off. `blockedReason` is never sent, as it can hold the words of an agent; the stage is.

`NoticeText` in the core builds this from typed fields and has no parameter for other text, so that a test can hold it. A requester who writes a secret into the first line of an intent sends it to Slack: accepted, and in the README.

### 7. Sending

- A message is `PENDING` until Slack answered. One that was being sent when the process died is sent again: a rare second message is better than none.
- 429 waits for `Retry-After`; 5xx and network errors retry with growing delays up to 5 minutes. `RESULT` is given up after 24 hours, the others when they are over.
- Refusals that a retry does not change (`channel_not_found`, `user_not_found`, `account_inactive`) end the message as `FAILED`, with a warning. Such a person counts as not reachable.
- If `chat.update` is refused for good, the message stays as it is. Its buttons then lead to a refusal, which is safe.
- Metrics: messages sent and failed, by kind, and whether the connection stands.

### 8. Settings

| Setting | Meaning |
| --- | --- |
| `ASF_SLACK_BOT_TOKEN_FILE` | file with the bot token (`xoxb-`, scope `chat:write`) |
| `ASF_SLACK_APP_TOKEN_FILE` | file with the app token (`xapp-`, scope `connections:write`) |
| `ASF_SLACK_API_URL` | for tests; another host than Slack's only on this machine |
| `ASF_GATE_REMINDER` | time until the reminder, `24h`; at least 1 minute |

Both token files or neither. With them, `ASF_PUBLIC_URL` and `ASF_PORTAL_DIR` are required, as every message leads to the portal. A mistake in the settings stops the start and names the setting; a Slack that does not answer does not. A token that Slack refuses is logged as an error and tried again every 5 minutes.

Without the settings the subscriptions insert nothing, so configuring Slack later does not send a pile of old news. Gates that are open at that moment are not announced either; the README says so.

The control plane holds the tokens, like the key of the GitHub App. No other process gets them.

## Risks / Trade-offs

- [A Slack account is taken over and approves] → Only for users with `slack`, never the requester's own change, and recorded and announced to the other approvers. The owner accepted all tiers.
- [People approve without looking] → The confirmation shows the points that need attention and the link. Whether decisions got faster and worse cannot be seen: the journal does not say that one came from chat.
- [Slack learns titles, repositories and names] → Off by default; the list of what is sent is in the README and held by a test.
- [`showDecidable` for every user, open gate and tick] → Only users with `slack`, and gates are looked at again every 5 seconds at most. A few hundred lookups at the size this factory is made for.
- [Two control planes later (`replicate-control-plane`)] → The lease keeps them from sending twice, and Slack gives each payload to one of the connections, which both can handle.

## Migration Plan

A new schema `channels` with a Flyway history of its own, and nothing changed in others. `dbos.application.version` stays, as no workflow step changes. Going back: remove `slack` from the users file first, as the old release refuses unknown keys; the schema can stay.
