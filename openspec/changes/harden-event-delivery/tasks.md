# Tasks

## 1. Retry with delays and set aside

- [x] 1.1 Add the migration `V2` of the `platform` schema with the columns and indexes of design.md, and the test dependencies (Spring Boot test, Flyway, PostgreSQL in Testcontainers) to `asf-platform-messaging`, and verify with a first test of the module that events from before `V2` are pending and due after it
- [x] 1.2 Add the calculation of the wait as a plain class, and verify with a unit test that it doubles from the first delay, stops at the maximum, does not overflow, and adds up to 3,511 seconds for 20 attempts
- [x] 1.3 Let `OutboxRelay` read the events that are due, and record a failure in a second transaction, and verify with tests against PostgreSQL: more than 100 failing events do not stop a new one; an `Error` and an unreadable payload count as failures and the batch goes on; a failed event is not retried before its time and is delivered once its handler works; the last allowed failure sets `failed_at` and the error, after which the event is not delivered; a failure recorded after another replica delivered the event changes nothing
- [x] 1.4 Configure `asf.outbox.max-attempts`, `retry-delay` and `max-retry-delay` in the control plane, refuse values that are not above zero, and verify with a test that the process does not start with such a value and that `FirstSliceTest` passes
- [x] 1.5 Update the `AGENTS.md` of `asf-platform-messaging` (contents, rules, tests) and the section "One transition per event" in the root `AGENTS.md`, and verify that neither still says that a failing event stays pending for ever

## 2. See and replay failed events

- [x] 2.1 Add `FailedEvents` to `asf-platform-messaging` with the list and the replay, and verify with tests against PostgreSQL: the list has only events that were set aside, oldest failure first and at most 100; a replayed event is delivered with the same event ID; one that fails again is set aside after the full number of attempts; a pending, delivered or unknown event is refused and stays unchanged
- [x] 2.2 Add the module `asf-platform-messaging-rest-api` with `GET /events/failed` and `POST /events/{eventId}/replay` and their answers 404 and 409, wire it into the control plane, and verify in `FirstSliceTest` that an event set aside by SQL appears in the list, that a replay answers 202 and moves its work item on, and that a second replay answers 409
- [x] 2.3 Write the `AGENTS.md` of the new module, name it in those of `asf-platform` and `asf-control-plane-runtime`, document listing and replaying in the README with the loop that replays everything in the list, and verify that the commands work as written

## 3. Remove delivered events

- [x] 3.1 Add `OutboxCleanup` to `asf-platform-messaging`, and verify with tests against PostgreSQL: an event delivered longer ago than the retention is removed, also when there are more than one batch of them; one that was recorded long ago but delivered recently is kept, and so are old events that are pending or set aside
- [x] 3.2 Schedule it in `PlatformConfiguration` with `ASF_OUTBOX_RETENTION` and `asf.outbox.cleanup-interval`, refuse values that are not above zero, and verify with a test that the process does not start with such a value, and in `FirstSliceTest` that the schedule removes an expired event
- [x] 3.3 Add `ASF_OUTBOX_RETENTION` to the configuration table of the README, describe the upgrade and going back under "Upgrade", update the `AGENTS.md` of `asf-platform-messaging` and `asf-control-plane-runtime`, note in the proposal of `record-audit-trail` that it must copy events through a `Subscription` before they expire, and verify that the table and `application.yaml` have the same default

## 4. Final check

- [x] 4.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
