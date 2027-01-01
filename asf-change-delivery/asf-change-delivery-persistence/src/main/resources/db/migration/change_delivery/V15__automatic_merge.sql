-- What the last look found about merging without a person and what the last request rested on, as JSON, and whether
-- the factory merged. All null where nobody may merge but people, and in rows from before.
alter table change_set
    add column merge_outlook text,
    add column merge_grounds text,
    add column merged_automatically boolean;
