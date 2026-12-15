# asf-change-delivery-persistence

JPA implementation of `ChangeSetRepository`.

## Contents

- Package `changeset`: `ChangeSetRepositoryJpa`, `ChangeSetJPA` and its Spring Data helper

## Rules

- Owns the `change_delivery` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `exclusively` takes `pg_advisory_xact_lock` on its own connection, so that a cancel is not blocked by a delivery that is pushing. The other methods use `REQUIRES_NEW` for the same reason.
- Events are appended in the same transaction as the state change, translated to the types in `api`.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-change-delivery-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `PullRequestIT` (`asf-e2e-tests`).
