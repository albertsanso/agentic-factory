# Tasks

## 1. Tests independent of the caller's locale

- [x] 1.1 Set `LC_ALL=C.UTF-8` for Surefire and Failsafe in the root `pom.xml`, and verify that `env -u LANG -u LC_ALL -u LC_CTYPE ./mvnw verify` passes `SandboxIT.handsChangesToTheNextSandbox`
- [x] 1.2 Extend `SandboxIT` with a file whose name contains non-ASCII characters, written and read back through command arguments, and verify that it passes and that no other file changes

## 2. Startup check

- [x] 2.1 Add the check of `sun.jnu.encoding` to the execution runtime with its test dependency, and verify with unit tests that `UTF-8` passes and `ANSI_X3.4-1968` fails with a message that names `LANG=C.UTF-8`
- [x] 2.2 Start the packaged execution jar once with no locale variables and once with `LANG=C.UTF-8`, and verify that the first exits with the message and serves nothing, and the second starts
- [x] 2.3 State in the README that the execution process needs a UTF-8 locale, and verify that the documented way of setting it lets the process start
