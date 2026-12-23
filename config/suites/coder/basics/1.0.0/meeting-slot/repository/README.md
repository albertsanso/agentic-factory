# Meetings

`firstSlot` returns the earliest start of a meeting of the given length, or nothing if there is none.

- The meeting starts at or after `earliest` and ends at or before `latest`.
- It lies, for every person, within one of their working periods. A working period starts on each day from Monday
  to Friday of their own zone at the local time `from` and ends at the next local time `to`: on the same day, or on
  the following day if `to` is not after `from`. So a night shift that starts on Friday ends on Saturday. If `from`
  equals `to`, the period lasts to the same local time of the following day.
- A local time that a change of the clocks skips is moved forward by the length of the gap; one that occurs twice
  means the earlier of the two, both for `from` and for `to`. The length of a meeting is real elapsed time.
- It does not overlap any busy interval. An interval includes its start and excludes its end, so a meeting may
  start where one ends and end where one starts. Busy intervals come in any order, may overlap, and one whose end is
  not after its start is empty.
- Working periods of one person that touch or overlap count as one.
- The length is above zero. Without any person, only `earliest` and `latest` limit the meeting.
