# asf-execution-core

Sandbox use cases and limits, independent of the container tool.

## Contents

- Package `domain.model`: `Changes`, `EgressRecord`, `Merge`, `Program`, `ProgramResult`, `RawResult`, `Application`, `ApplicationStart`, `StartedApplication`, `ApplicationRequest`, `ApplicationResponse`, `Header`, `Repository` (with its `egress` allow-list, validated), `SandboxKey` (entities and value objects)
- `CreateSandboxCommand`, `RunProgramCommand`, `DrainEgressCommand`, `DestroySandboxCommand`, `FindSandboxChangesQuery`, `FindConflictsQuery`, `FindRepositoriesQuery`, `StartApplicationCommand`, `RequestApplicationCommand`: the way in, each with its handler; each pair in its own `application.<use case>` package
- `SandboxService`: does the work; used only by the handlers
- `ApplicationService`: starts the application of a sandbox and passes requests to it; `Previews` (the image of the door and the longest lifetime)
- `SandboxKey`, `Program`, `ProgramResult`, `Changes`, `SandboxFailure`: values they carry
- `ContainerRuntime`, `SourceControl`: outbound ports, in package `domain.port`
- `Repository`: URL, image and allow-list

## Rules

- Does not depend on `asf-execution-api`; the REST adapter translates.
- A sandbox for `SCAN` (`Purpose`) takes the image and the egress list of the `Scanner`, never those of the repository; without an image it is rejected, naming `ASF_SANDBOX_SCANNER_IMAGE`.
- A new handler must be registered in `ExecutionApplication`.
- Changes are collected by Git inside the sandbox, because the agent may have tampered with its settings.
- A starting change with `threeWay` is applied with `git apply --3way --index`: conflicts stay in the files as markers and unmerged entries, instead of failing the sandbox. The patch is then collected against the new base, so a conflict resolved by the agent is in it. Git cannot merge a file that was added on both sides: that start fails.
- A `Merge` is a three-way merge of whole states, since two patches with a common part do not fit on top of each other: a commit for each of ancestor, theirs and ours, `git cherry-pick --no-commit` of theirs on ours, then `HEAD` back at the base commit, so that changes are collected as ever. It works with old versions of Git. Conflicts stay as markers and unmerged entries; a patch that does not fit the base commit is `REJECTED`.
- A sandbox for `PREVIEW` has an `Application`, and no other has. Its lifetime is cut to `asf.sandbox.max-preview-lifetime`, and without an image for the door it is rejected, naming `ASF_SANDBOX_EGRESS_PROXY_IMAGE`.
- An application is started in the background by a shell script; its output goes to `/tmp/asf-application.log`, cut to its end above 1 MB. It is ready once its path answers below 400. A request is passed once and never repeated; a body has at most 20 MB, and a sandbox at most 16 open requests (until the body of an answer is closed).
- A sandbox that is gone, even during collection, has no changes; this is not an error.
- `run` reads the proxy's new records after each program and returns them in `ProgramResult.egress`; a failed read leaves them for the next one. `DrainEgressCommand` returns the rest, each record once: it is a command because it moves the cursor.
- Limits: 10 minutes per command, 2 MB of output, and a patch up to the configured size (20 MB by default), in any encoding.
- A patch is never decoded: the Git commands that carry one go through `ContainerRuntime.runRaw`, and truncated raw output is an error, as nothing would mark the gap.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`
- Used by: `asf-execution-adapter-docker`, `asf-execution-rest-api`

## Tests

`./mvnw test -pl asf-execution/asf-execution-core -am` (`SandboxServiceTest`, `ApplicationServiceTest`).
