-- Why work could not wait for the next iteration, in the words of its requester; null if nobody said anything.
alter table intent add column urgent_reason text;
