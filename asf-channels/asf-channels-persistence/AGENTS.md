# asf-channels-persistence

JPA implementation of `NoticeRepository`.

## Contents

- `notice`: `NoticeJPA` with `MessageJPA`, and `NoticeRepositoryJpa`; recording and the claim of the sweep are plain SQL
- `db/migration/channels`: the schema `channels`

## Rules

- `record` takes an advisory lock on the subject, so that two events at once make one notice; partial unique indexes hold the same.
- The IDs of the events are kept (`notice_event`), so that a repeated event makes none.
- The claim (`claimed_until`, `next_check_at`) is no part of the entity.
- Nothing of a notice is removed.

## Dependencies

- Uses: `asf-channels-core`, Spring Data JPA
- Used by: `asf-control-plane-runtime`

## Tests

No tests of its own. `ChannelsPersistenceTest` (`asf-control-plane-runtime`) runs it against PostgreSQL.
