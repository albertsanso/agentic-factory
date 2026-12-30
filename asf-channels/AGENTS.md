# asf-channels

Bounded context that reaches people in a chat system and takes their decisions. Runs inside the control plane. It works only with Slack token files; without them it keeps nothing.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-channels-core](asf-channels-core/AGENTS.md) | The `Notice` aggregate, what each message says, and bringing messages in line with the work. |
| [asf-channels-persistence](asf-channels-persistence/AGENTS.md) | JPA implementation of `NoticeRepository`, in the schema `channels`. |
| [asf-channels-adapter-slack](asf-channels-adapter-slack/AGENTS.md) | Slack: direct messages, dialogs and the Socket Mode connection. |

## How it fits together

```
outbox event --> subscription: record a notice (idempotent) --> schema "channels"
                                                                      |
                              NotificationSweep, own threads, lease   v
            ask governance / work management what is true now --> compare with the messages
                                                                      |
                                send what is missing, change what is over, remind

button or dialog in Slack --> adapter --> OpenDecisionQuery / DecideCommand --> GateDecisions of governance
```

There is no `-api` module: no other context uses channels.

## Builds

`BROKEN_BRANCH` tells the author of a broken commit of a watched branch, or the operators; `BLOCKED` work of the requester `factory` goes to the operators. A `RELEASE` notice has no work item: it asks those who can sign a submitted release (`ReleaseSignOffs`), with a link and no decision, and is reminded and escalated as a gate is.
