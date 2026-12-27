# Proposal

## Why

A change is checked only by tests that run inside its sandbox. Nobody can look at the running result before they approve or merge it, and the factory itself never sees whether the application still starts and works as a whole.

## What Changes

- Let a repository say how its application starts: a command, a port and a path that answers when it is ready.
- Run the end-to-end tests of the repository against the running change, as a check that a workflow can require before anybody approves.
- Let people start a preview of a change from its work item and open it in the browser, while it waits for approval or its pull request is open. It follows new versions at the same address and ends with the pull request or its time limit.
- Work the same with local containers and on a cluster.

## Capabilities

### New Capabilities

- `preview-environments`: temporary, running instances of a change that people open

### Modified Capabilities

- `change-verification`: a stage can require that the end-to-end tests pass

## Impact

- **Affected:** `asf-execution` (starting an application, reaching it through a helper beside the sandbox, both adapters, the image `asf/egress-proxy`); new `asf-preview` (state, lifecycle and the pages under the address of a preview); `asf-quality` and `asf-platform-kernel` (the check); `asf-project-workflow` (refusing a workflow whose check has no settings); `asf-platform-portal` (previews end with the session); `asf-change-delivery` (what the branch of a pull request holds now); `asf-control-plane-runtime`, `portal`, `deploy/`, `config/repositories.yaml`.
- **New for operators:** a second port of the control plane, only for previews, and for use beyond one machine a wildcard name with its certificate, on a domain other than that of the portal. Nothing changes for those who configure neither.
- **Roadmap phase:** 2
- **Depends on:** `deliver-pull-requests`, `run-sandboxes-on-kubernetes`, `close-sandbox-network-gateway`

## Out of scope

- Companion services such as a database container. An application needs one that is embedded or in the image of its sandbox.
- Manifests or Compose files of the repository: generated code would decide what is deployed.
- Previews for people without an account of the factory, and previews that start by themselves.
- WebSockets.
- Comparing screenshots. A repository can do it in its own end-to-end tests.
