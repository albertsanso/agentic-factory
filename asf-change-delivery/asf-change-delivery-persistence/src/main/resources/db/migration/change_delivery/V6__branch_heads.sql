-- The head that the last check saw on the branch of a pull request, and the commit that the factory made of the change
-- that it delivered last, which is null if it merged what people pushed. Null for change sets from before.
alter table change_set add column seen_head text;
alter table change_set add column delivered_head text;
