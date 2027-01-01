# asf-platform

Shared kernel and technical libraries. Not a bounded context: it owns no domain concept.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-platform-kernel](asf-platform-kernel/AGENTS.md) | Types that several contexts need in their contracts. |
| [asf-platform-messaging](asf-platform-messaging/AGENTS.md) | Transactional outbox and in-process event delivery, with retries and retention; the lease and the start lock of replicas. |
| [asf-platform-messaging-rest-api](asf-platform-messaging-rest-api/AGENTS.md) | HTTP to list and replay events that were set aside. |
| [asf-platform-security](asf-platform-security/AGENTS.md) | Keys and short-lived tokens that identify one process to another. |
| [asf-platform-web](asf-platform-web/AGENTS.md) | Spring Security setup that checks the token of each request against the rules of a process. |
| [asf-platform-portal](asf-platform-portal/AGENTS.md) | Sign-in of the web portal with name and password, its sessions, and serving its files. |
| [asf-platform-observability](asf-platform-observability/AGENTS.md) | Traces, metrics and health that all processes share. |
| [asf-platform-github](asf-platform-github/AGENTS.md) | The GitHub App and the REST and GraphQL calls to GitHub. |

## How it fits together

Keep the kernel minimal: no entities, and no logic shared for convenience.
