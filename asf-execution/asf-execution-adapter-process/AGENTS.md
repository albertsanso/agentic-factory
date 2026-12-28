# asf-execution-adapter-process

What the adapters of both platforms of sandboxes share, as each drives a command line: programs, Git and the records of the proxy.

## Contents

- `Processes`: runs host programs without a shell, with bounded output that stays bytes until it is read as text. `runToMarker` reads until both outputs hold an end marker and then ends the program, for one that does not end by itself
- `DoorChannel`: the client of the door of `asf-execution-egress-proxy`, over the one command that stays open into it; a broken one is replaced for the next request, and nothing is sent twice
- `GitSourceControl`: implements `SourceControl`
- `ProxyRecords`: reads the JSON lines of `asf-execution-egress-proxy`; change both together
- In the test jar, `SandboxContract`, `SandboxEgressContract` and `PreviewContract`: what a sandbox does on every platform. Each adapter extends them in an `*IT` and says how it makes a runtime

## Rules

- Git runs on the host: remove the remote from the checkout, and keep Git messages (they can contain the URL) away from agents.
- A test of a contract must not depend on one platform; what only one has stays with its adapter. A new case runs on both.

## Dependencies

- Uses: `asf-execution-core`, `asf-execution-egress-proxy` (`Frames`)
- Used by: `asf-execution-adapter-docker`, `asf-execution-adapter-kubernetes`; their tests use the test jar

## Tests

`./mvnw test -pl asf-execution/asf-execution-adapter-process -am` (`ProcessesTest`).
