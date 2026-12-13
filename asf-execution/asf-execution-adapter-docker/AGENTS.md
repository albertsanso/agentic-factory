# asf-execution-adapter-docker

Implements the ports with the Docker or Podman command line and with Git.

## Contents

- `DockerRuntime`: implements `ContainerRuntime`
- `GitSourceControl`: implements `SourceControl`
- `Processes`: runs host programs without a shell, with bounded output

## Rules

- Do not weaken the container: no network, no capabilities, non-root, read-only system, memory and process limits, limited lifetime.
- Git runs on the host here: remove the remote from the checkout, and keep Git messages (they can contain the URL) away from agents.

## Dependencies

- Uses: `asf-execution-core`
- Used by: `asf-execution-runtime`

## Tests

`./mvnw clean verify -pl asf-execution/asf-execution-adapter-docker -am` (`ProcessesTest`, and `SandboxIT` with real containers).
