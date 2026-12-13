# Proposal

## Why

Some claims rest on a fake model or on one machine. No run has used the real Claude API, sandboxes were only tested with Podman, and the crash test of 300 intents predates the sandbox. There is no CI, and the project is not yet in a Git repository.

## What Changes

- Put the project in a Git repository on GitHub, with a GitHub Actions build that runs all tests.
- Run the sandbox and end-to-end tests with Docker in CI, and keep running them with Podman locally.
- Run an opt-in smoke test against the real Claude API on a demo repository, limited to $2 per run. It never runs in CI.
- Repeat the crash test with sandboxes and several workers.
- Add red-team tests with poisoned files and intents.

## Capabilities

### New Capabilities

None. This change sets `skip_specs: true`.

### Modified Capabilities

None.

## Impact

- **Affected:** Build, tests and documentation only; no change in behaviour. Defects that this finds become changes of their own.
- **Roadmap phase:** 1
- **Depends on:** nothing
