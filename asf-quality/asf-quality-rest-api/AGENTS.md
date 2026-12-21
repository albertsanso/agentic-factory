# asf-quality-rest-api

`VerificationController`: `GET /work-items/{id}/verifications` and `POST /work-items/{id}/accepted-findings`. It reaches the domain through the buses only. Who may call which is a rule in `SecurityConfiguration` of the control plane; who may accept a finding is up to the handler.

## Tests

No tests of its own. Covered by `FirstSliceTest` and `VerificationSliceTest` (`asf-control-plane-runtime`).
