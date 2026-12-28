# Proposal

## Why

The factory never contacts anyone. Blocked work and open gates are only noticed by asking the API or looking at the portal.

## What Changes

- Send people a direct message in Slack when they can decide a gate, when their work is blocked or a budget is used up, and when their work has a result.
- Remind them when a gate stays open, and tell the operators when that does not help.
- Let people approve a gate or request changes in Slack, under the rules of the API.
- Keep a message true: once a gate is closed or work goes on, it says so and offers nothing any more.

## Capabilities

### New Capabilities

- `notifications`: reaching people and taking their decisions

### Modified Capabilities

None.

## Impact

- **Affected:** new `asf-channels` (`-core`, `-persistence`, `-adapter-slack`) with a schema of its own; `asf-governance` (deciding gates for another context); `asf-control-plane-runtime` (users, subscriptions, a sweep, settings); `scripts/identities.sh`, `deploy/`, `README.md`.
- **New for operators:** a Slack app of their own workspace with two tokens, and the Slack member ID of each user in the users file. Nothing changes for those who configure neither.
- **Roadmap phase:** 3
- **Depends on:** `add-risk-gates`

## Out of scope

- Answering blocked work in chat. Its question is in the words of an agent, which may quote source code; the message links to the portal.
- Retrying, cancelling or submitting work in chat, and slash commands.
- Messages to channels, by e-mail or in other chat systems.
- Deputies, and settings of each person about what they receive.
- Approvals that are not gates: scopes of iterations, external tools, agent versions and policies.
