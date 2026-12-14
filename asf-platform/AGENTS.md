# asf-platform

Shared kernel and technical libraries. Not a bounded context: it owns no domain concept.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-platform-kernel](asf-platform-kernel/AGENTS.md) | Types that several contexts need in their contracts. |
| [asf-platform-messaging](asf-platform-messaging/AGENTS.md) | Transactional outbox and in-process event delivery, with retries and retention. |
| [asf-platform-messaging-rest-api](asf-platform-messaging-rest-api/AGENTS.md) | HTTP to list and replay events that were set aside. |

## How it fits together

Keep the kernel minimal: no entities, and no logic shared for convenience.

Planned but not present yet: `asf-platform-web`, `-observability`, `-security`, `-test`.
