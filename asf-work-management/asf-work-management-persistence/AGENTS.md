# asf-work-management-persistence

JDBC implementation of `WorkItemRepository`.

## Contents

- `JdbcWorkItemRepository`

## Rules

- Owns the `work_management` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- Do not read tables of other schemas. Events go to the outbox in the same transaction.

## Dependencies

- Uses: `asf-work-management-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `FirstSliceTest` (`asf-control-plane-runtime`) and `DeliveryIT` (`asf-e2e-tests`).
