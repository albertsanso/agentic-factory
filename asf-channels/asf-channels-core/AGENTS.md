# asf-channels-core

The `Notice` aggregate with its `Message`s, what is sent, and the use cases.

## Contents

- `Notice` (`GATE`, `BLOCKED`, `BUDGET`, `RESULT`, `BROKEN_BRANCH`, `RELEASE` or `REGRESSION`, which has no work item and goes to those on call, asked through `DeploymentRegressions`) with `Message`s (first, reminder, operators); `MessageContent`: what a message says, for any chat system; in `domain.model`
- Ports: `NoticeRepository`, `Chat` (post and update, failing with a `ChatFailure`), `Contacts` (who has a chat account), `ChatMeter`
- `NoticeKeeper`: brings the messages of one notice in line with what is true now
- `NoticeText`: writes everything that is sent
- `RecordNoticeCommand`, `ClaimNoticeCommand`, `RenewNoticeCommand`, `AdvanceNoticeCommand`: the way in for events and the sweep
- `OpenDecisionQuery` (`DecisionOpening`), `DecideCommand`: the way in for what people do in chat

## Rules

- A notice of a gate and of a result exists once for good; blocked work and a used up budget have one that has not ended, which further events join.
- An ended notice never becomes current again. It only corrects its messages, and is settled when nothing is left.
- Before each message, of any kind, the reader's access to the project is asked. Without it nothing is sent, and a sent message is changed to say nothing about the work.
- Nothing is sent about a work item that does not exist: trials and replays.
- What was never sent about something that is over is dropped.
- Who can decide is what `GateDecisions.deciders` says; there is no rule of its own here.
- Only `NoticeText` writes messages. Of the free text of a work item it takes the first line of the intent, and for work from a requirement not even that. Never add a parameter for other text.
- A message is `PENDING` until the chat system answered, so one that was being sent when the process stopped is sent again.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).
- A message about a gate that needs signatures offers no approval in chat, only the link to the portal and requests for changes (`MessageContent.Decide.needsSignature`).

## Dependencies

- Uses: `asf-platform-kernel`, `asf-governance-api`, `asf-work-management-api`, `asf-project-workflow-api` (`Projects`), `commons-core`, `slf4j-api`
- Used by: `asf-channels-persistence`, `asf-channels-adapter-slack`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-channels/asf-channels-core -am` (`NoticeKeeperTest`, `NoticeTextTest`, `DecisionTest`, on a fixed clock that `World` moves).
- The notice `ACTION`: an agreed action on production that failed to start or of which nobody knows, to those on call.
