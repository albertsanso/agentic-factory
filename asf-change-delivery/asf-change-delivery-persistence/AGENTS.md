# asf-change-delivery-persistence

JPA implementation of `ChangeSetRepository`.

## Contents

- Package `changeset`: `ChangeSetRepositoryJpa`, `ChangeSetJPA` and its Spring Data helper
- Package `pullrequestreview`: `PullRequestReviewRepositoryJpa` with its rows of the review and its earlier and new findings (`V4`)

## Rules

- Owns the `change_delivery` schema. Add a new `V<n>__*.sql`; never edit an applied migration.
- `exclusively` takes `pg_advisory_xact_lock` on its own connection, so that a cancel is not blocked by a delivery that is pushing. The other methods use `REQUIRES_NEW` for the same reason.
- Events are appended in the same transaction as the state change, translated to the types in `api`.
- `update(…, alongside)` runs the work of another context (the import of a branch) in the same transaction: the repositories of the other contexts join the one that is running.
- `V2` adds what is known of a followed pull request, `change_set_author`, `change_set_factory_commit` and `feedback`.
- `V5` adds `people_committed`, null for merges from before; then known authors still tell that people committed (`PullRequestEnd.of`).
- `ends` reads many change sets with one statement and loads none of them.
- `insertUnlessInProgress` joins the transaction of the caller, so that a review and its work item are stored together or not at all.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-change-delivery-core`, `asf-platform-messaging`
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. Covered by `WorkFactsPersistenceTest` and `FirstSliceTest` (`asf-control-plane-runtime`) and `PullRequestIT` (`asf-e2e-tests`).

- Migration `V6` adds `seen_head` and `delivered_head` to `change_set`.

## Builds

Plain JDBC in `buildfailure` (`V7`), `builddiagnosis` (`V8`, unique for an unfinished diagnosis of a pull request and of a branch) and `watchedbranch` (`V9`).
