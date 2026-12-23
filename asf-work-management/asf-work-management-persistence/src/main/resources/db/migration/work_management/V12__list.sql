-- For the list of work items, which is read from the newest intent to its work item.
create index intent_received_at on intent (received_at desc, id);
create index work_item_intent on work_item (intent_id);
