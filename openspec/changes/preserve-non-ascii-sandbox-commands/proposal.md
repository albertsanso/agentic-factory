# Proposal

## Why

When the execution process runs without a UTF-8 locale, Java replaces every non-ASCII character in process arguments with `?`. A command from an agent then reaches the sandbox changed and can still succeed. In a shell script `?` is also a wildcard, so the command can act on other files than the ones named.

Seen on JDK 25: without `LANG`, `SandboxIT.handsChangesToTheNextSandbox` gets `?n?` where it wrote `ünï`. With `LANG=ca_ES.UTF-8` it passes. A probe showed the same for process arguments and environment values, and that non-ASCII file paths are rejected. Text sent over standard input arrives intact.

## What Changes

- The execution process refuses to start when it cannot pass text on unchanged, and says how to fix it. **BREAKING** for a deployment that now starts it without a UTF-8 locale.
- The build runs its tests under a UTF-8 locale, whatever the caller's locale is.
- The README names the requirement.

## Capabilities

### New Capabilities

- `sandbox-commands`: how commands and their text reach a sandbox

### Modified Capabilities

None.

## Impact

- **Affected:** `ExecutionApplication`, the Surefire and Failsafe settings in `pom.xml`, `SandboxIT`, `README.md`.
- **Also reached by the defect:** `run_command`, and the file path of `read_file`, `edit_file` and `write_file`. File contents and patches go over standard input and are not affected.
- **Related:** `package-deployment` has to set a UTF-8 locale for the execution process.
- **Roadmap phase:** 1
- **Depends on:** nothing
