# asf-preview-core

The domain of previews. Plain Java, no framework.

## Contents

- `domain.model`: `Preview` (aggregate; states `STARTING`, `RUNNING`, `FAILED`, `ENDING`, `ENDED`), `Generation` (one version in a sandbox of its own), `PreviewVersion`, `PreviewRule`, `Visit`
- `domain.event`: `PreviewStartedEvent`, `PreviewVersionShownEvent`, `PreviewEndedEvent`
- `domain.port`: `PreviewRepository`, `PreviewRules` (how a repository's application starts), `PreviewAddresses`, `VisitRepository`, `VisitorSessions`
- `application.startpreview`, `stoppreview`, `claimpreview`, `renewpreview`, `advancepreview`, `findpreview`, `openvisit`, `entervisit`, `routevisit`
- `VersionChoice` (which version to show, from the status of the work item, its gate and its branch), `Launcher` (sandbox, build, start), `PreviewAdvance` (the step of the sweep), `PreviewDetails`, `PreviewRejected`

## Rules

- One live preview (`STARTING` or `RUNNING`) for each work item, and at most `ASF_PREVIEW_MAX` in all.
- A new version starts while the old one answers and takes over once ready. If it fails, the preview fails and the old one is removed too: showing an old version to somebody who approves a new one is worse than showing none.
- Versions that agents work on are never shown. A delivered branch is the same version as the gate showed, so an approval restarts nothing.
- The sandbox ID follows from the preview and the generation, so a crash cannot leave one that nobody knows.
- Every step of `PreviewAdvance` can be repeated. A sandbox that cannot be had is tried again; a refused or lost one fails the preview.
- A visit holds no right: `routevisit` asks at each request. Tickets and cookies are kept as hashes only.
- The output of an application is data of generated code. It is stored for the person who looks, never in an event.

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`, the `api` of work management, agent execution, governance, change delivery, project workflow and execution
- Used by: `asf-preview-persistence`, `asf-preview-rest-api`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-preview/asf-preview-core -am` (`PreviewTest`: every transition; `VersionChoiceTest`: each state of a work item; `PreviewAdvanceTest`: with a stand-in for execution).
