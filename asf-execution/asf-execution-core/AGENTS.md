# asf-execution-core

Sandbox use cases and limits, independent of the container tool.

## Contents

- Package `domain.model`: `Changes`, `Program`, `ProgramResult`, `Repository`, `SandboxKey` (entities and value objects)
- `CreateSandboxCommand`, `RunProgramCommand`, `DestroySandboxCommand`, `FindSandboxChangesQuery`, `FindRepositoriesQuery`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `SandboxService`: does the work; used only by the handlers
- `SandboxKey`, `Program`, `ProgramResult`, `Changes`, `SandboxFailure`: values they carry
- `ContainerRuntime`, `SourceControl`: outbound ports, in package `domain.port`
- `Repository`: URL and image

## Rules

- Does not depend on `asf-execution-api`; the REST adapter translates.
- A new handler must be registered in `ExecutionApplication`.
- Changes are collected by Git inside the sandbox, because the agent may have tampered with its settings.
- A sandbox that is gone, even during collection, has no changes; this is not an error.
- Limits: 10 minutes per command, 2 MB of output, 5 MB patch in valid UTF-8.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`
- Used by: `asf-execution-adapter-docker`, `asf-execution-rest-api`

## Tests

`./mvnw test -pl asf-execution/asf-execution-core -am` (`SandboxServiceTest`).
