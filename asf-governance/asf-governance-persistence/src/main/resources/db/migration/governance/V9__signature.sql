-- Whether an approval of a gate must be a signature, and what the signature of a decision says. No gate and no
-- decision from before needed one.
alter table governance.gate add column needs_signature boolean not null default false;
alter table governance.gate_decision add column meaning text;
