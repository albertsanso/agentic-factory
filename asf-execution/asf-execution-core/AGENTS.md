# asf-execution-core

Sandbox use cases and limits, independent of the container tool.

## Contents

- Package `domain.model`: `Changes`, `EgressRecord`, `Program`, `ProgramResult`, `Repository` (with its `egress` allow-list, validated), `SandboxKey` (entities and value objects)
- `CreateSandboxCommand`, `RunProgramCommand`, `DrainEgressCommand`, `DestroySandboxCommand`, `FindSandboxChangesQuery`, `FindRepositoriesQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `SandboxService`: does the work; used only by the handlers
- `SandboxKey`, `Program`, `ProgramResult`, `Changes`, `SandboxFailure`: values they carry
- `ContainerRuntime`, `SourceControl`: outbound ports, in package `domain.port`
- `Repository`: URL, image and allow-list

## Rules

- Does not depend on `asf-execution-api`; the REST adapter translates.
- A new handler must be registered in `ExecutionApplication`.
- Changes are collected by Git inside the sandbox, because the agent may have tampered with its settings.
- A starting change with `threeWay` is applied with `git apply --3way --index`: conflicts stay in the files as markers and unmerged entries, instead of failing the sandbox. The patch is then collected against the new base, so a conflict resolved by the agent is in it. Git cannot merge a file that was added on both sides: that start fails.
- A sandbox that is gone, even during collection, has no changes; this is not an error.
- `run` reads the proxy's new records after each program and returns them in `ProgramResult.egress`; a failed read leaves them for the next one. `DrainEgressCommand` returns the rest, each record once: it is a command because it moves the cursor.
- Limits: 10 minutes per command, 2 MB of output, 5 MB patch in valid UTF-8.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`
- Used by: `asf-execution-adapter-docker`, `asf-execution-rest-api`

## Tests

`./mvnw test -pl asf-execution/asf-execution-core -am` (`SandboxServiceTest`).
