# Cron

`next(expression, after)` returns the first time strictly after `after` that the expression matches, in the zone of
`after`, or nothing if it never matches.

- Five fields separated by one or more spaces or tabs: minute (0-59), hour (0-23), day of month (1-31), month
  (1-12 or `JAN`-`DEC`), day of week (0-7 or `SUN`-`SAT`, where 0 and 7 are both Sunday). Names ignore case.
- A field is a list, separated by commas, of `*`, a value, a range `a-b` with `a <= b`, each optionally with a step
  `/n` of at least 1. `a/n` without a range means from `a` to the maximum of the field. A range of days of the week
  may end in 7.
- As in Vixie cron: if both day of month and day of week are restricted, a day matches if either does. A day field
  is unrestricted when it starts with `*`, also as `*/2`; then both must match.
- Times are local times of the zone. A time that a change of the clocks skips does not occur and is not moved. A time
  that occurs twice matches only the first time.
- Anything else throws `IllegalArgumentException`.
