# asf-execution-core

Sandbox use cases and limits, independent of the container tool.

## Contents

- `SandboxService`: implements `SandboxApi`
- `ContainerRuntime`, `SourceControl`: outbound ports
- `Repository`: URL and image

## Rules

- Changes are collected by Git inside the sandbox, because the agent may have tampered with its settings.
- A sandbox that is gone, even during collection, has no changes; this is not an error.
- Limits: 10 minutes per command, 2 MB of output, 5 MB patch in valid UTF-8.

## Dependencies

- Uses: `asf-execution-api`
- Used by: `asf-execution-adapter-docker`

## Tests

`./mvnw test -pl asf-execution/asf-execution-core -am` (`SandboxServiceTest`).
