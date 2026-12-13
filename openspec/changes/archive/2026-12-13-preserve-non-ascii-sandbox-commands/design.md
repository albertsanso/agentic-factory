# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- `DockerRuntime.run` appends the command's arguments to `docker exec` or `podman exec`, and `Processes` starts that with `ProcessBuilder`. `GitSourceControl` passes repository URLs the same way.
- The JVM takes the encoding for arguments, environment values and file names from the locale at startup. It shows it in the system property `sun.jnu.encoding`. Without a locale it is `ANSI_X3.4-1968`.
- Starting the JVM with `-Dsun.jnu.encoding=UTF-8` changes nothing: the property still reports ASCII and the text is still replaced.
- `file.encoding` is UTF-8 in both cases, so checking it would not find the problem.
- Only the execution process starts other processes with text that comes from agents or configuration.

## Goals / Non-Goals

**Goals:**

- A command is never run in a changed form.
- An operator learns about a wrong environment at startup, not from a strange result.

**Non-Goals:**

- Working correctly in a non-UTF-8 locale.
- Locales inside the sandbox images. The bytes arrive intact when the host side is right.
- The console and log encoding of any process.

## Decisions

### Refuse to start instead of working around the locale

The execution runtime checks `sun.jnu.encoding` before it serves requests and fails with a message that names `LANG=C.UTF-8`. The check is a small method that takes the encoding name, so a unit test can cover both cases without changing the locale.

Alternatives:

- **Send the arguments to the sandbox over standard input**, encoded as UTF-8. It works in any locale, but it needs a decoding wrapper inside every sandbox image, competes with the command's own input, and does not help with file names or environment values on the host.
- **Restart the JVM with a corrected environment.** This hides the problem, and it complicates signals and process supervision.
- **Only document the requirement.** The failure stays silent for anyone who misses it.

### The build sets the locale for its tests

Surefire and Failsafe set `LC_ALL=C.UTF-8` for the test JVM, which the processes started by `DeliveryIT` inherit. Without it, the tests would depend on the shell that runs Maven, and the new check would stop `DeliveryIT` in a shell without a locale.

## Risks / Trade-offs

- [A deployment without a locale stops working after the update] → The error names the fix, and the README states the requirement.
- [`sun.jnu.encoding` is an internal property and could change in a later JDK] → The test with non-ASCII text in `SandboxIT` would still find a corrupted command.
- [A system has no `C.UTF-8` locale] → Any UTF-8 locale passes the check; the test settings can name another one.
