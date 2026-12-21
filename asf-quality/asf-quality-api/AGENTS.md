# asf-quality-api

Contract of verifications.

## Contents

- `VerificationApi` (request, withdraw) with `Criteria`, for the orchestrator
- `VerificationRecords`: the findings of the latest verification of each stage (`VerificationRecord`, `FindingRecord`), for governance and change delivery
- `StageVerified` (with `Verdict`), `FindingAccepted`: published events

## Rules

- Depends only on `asf-platform-kernel`. The events are stored in the outbox by class name: do not rename them.

## Tests

No tests of its own.
