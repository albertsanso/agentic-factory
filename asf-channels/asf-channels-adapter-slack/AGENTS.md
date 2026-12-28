# asf-channels-adapter-slack

Slack, with the JDK's HTTP and WebSocket clients and Jackson.

## Contents

- `SlackApi`: `auth.test`, `apps.connections.open`, `chat.postMessage`, `chat.update`, `views.open`, `views.update`; says which failures are permanent
- `SlackChat`: implements `Chat`
- `SlackBlocks`: Block Kit of messages and dialogs
- `SocketMode`: the connection, replaced when Slack asks or when it is silent or broken, with growing delays
- `SlackInteractions`: a button opens a dialog; the submitted dialog decides, through the buses
- Test jar: `FakeSlack`, Slack on this machine, also used by the end-to-end tests

## Rules

- No failure and no log line holds a token or more of Slack's answer than its error code.
- Text that is not a label of the factory is `plain_text` and escaped, so that nothing mentions anybody.
- An envelope is acknowledged at once; a submitted dialog is answered with "Being recorded" before anything is asked, as Slack waits 3 seconds.
- An account of another workspace than the bot's counts as unknown.
- What Slack does here follows its documentation. It has not been tried against Slack itself: the owner waived that trial. Check what you change against a real workspace where you can.

## Dependencies

- Uses: `asf-channels-core`, `jackson-databind`, `slf4j-api`
- Used by: `asf-control-plane-runtime`, `asf-e2e-tests` (test jar)

## Tests

`./mvnw test -pl asf-channels/asf-channels-adapter-slack -am` (`SlackAdapterTest`, against `FakeSlack`).
