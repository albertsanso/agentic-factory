# asf-quality-rest-api

`VerificationController`: `GET /work-items/{id}/verifications` and `POST /work-items/{id}/accepted-findings`. `EvaluationController`: `POST /evaluations` (202, 400 or 409 with the reason), `GET /evaluations` and `/evaluations/{id}`, `POST /evaluations/{id}/stop`. They reach the domain through the buses only. Who may call which is a rule in `SecurityConfiguration` of the control plane; who may accept a finding is up to the handler.

## Tests

No tests of its own. Covered by `FirstSliceTest` and `VerificationSliceTest` (`asf-control-plane-runtime`).
