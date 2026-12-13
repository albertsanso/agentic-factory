# Tasks

## 1. Listing in the execution process

- [x] 1.1 Add `SandboxApi.repositories()`, the query `FindRepositoriesQuery` in `asf-execution-core`, `GET /repositories` in `asf-execution-rest-api` and the client method, update the fakes of `SandboxApi` in the tests and the `AGENTS.md` of those modules, and verify with a unit test that the names are sorted and hold no URL

## 2. Intake in the control plane

- [x] 2.1 Let `SubmitIntentCommandHandler` reject an unknown repository and an unreachable execution process, add `FindRepositoriesQuery`, register both in `BusConfiguration`, answer 400, 503 and `GET /repositories` in `WorkItemController`, update the `AGENTS.md` of those modules, and verify with unit tests of the handler
- [x] 2.2 Give `FirstSliceTest` a fake execution endpoint, and verify over HTTP that an unknown repository answers 400 naming it and creates no work item, that the names are listed, and that an unreachable execution process answers 503
- [x] 2.3 Replace `anUnknownRepositoryIsReportedToTheAgent` in `DeliveryIT` with a case for rejection at intake, document `GET /repositories` and the two errors in the README, and verify the case passes

## 3. Final check

- [x] 3.1 Run `./mvnw clean verify` and `openspec validate --all --strict`, and verify that both pass
