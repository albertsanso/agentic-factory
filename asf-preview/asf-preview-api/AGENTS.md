# asf-preview-api

The events of previews.

## Contents

- `PreviewStarted` (who), `PreviewVersionShown` (generation and version), `PreviewEnded` (why, and who stopped it or null): each becomes an entry of the audit journal

## Rules

- Events are matched by their simple class names, so renaming one strands pending ones.
- No event carries output of an application.

## Dependencies

- Uses: `asf-platform-kernel`
- Used by: `asf-preview-persistence`, `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `AuditEventsTest` (`asf-control-plane-runtime`).
