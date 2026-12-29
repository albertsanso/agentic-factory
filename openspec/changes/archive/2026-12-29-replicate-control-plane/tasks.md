# Tasks

## 1. Try what the design rests on

- [x] 1.1 In a throwaway test with PostgreSQL, start a workflow whose step blocks, resume it from a second DBOS instance with another executor ID, then release the first: check that the second finishes, that the first cannot record its step, that attributes survive the resume, and that a cancelled workflow can be forked. Write what differs into design.md before going on
- [x] 1.2 With `podman-compose` and throwaway files, run two containers of one service behind HAProxy: check that the DNS of Podman gives both addresses, that a killed one is left out and a new one found, how the number is best set (`--scale` or `deploy.replicas`), and that `depends_on` with a health check works for two. Write the result into design.md, decision 7

## 2. Events that a release does not know

- [x] 2.1 Give `OutboxRelay` the known and the retired types, query only these, and refuse a subscription outside them; test in `OutboxRelayTest` an unknown event, more of them than a batch, a known one without a subscription and a retired one
- [x] 2.2 Offer the known types from `AuditEvents`, with an empty set of retired names, and wire them in `PlatformConfiguration`; verify that `AuditEventsTest` covers the set and that `FirstSliceTest` passes
- [x] 2.3 Log at each cleanup how many events of each unknown type wait; test it in `OutboxCleanupTest`
- [x] 2.4 Update `asf-platform-messaging/AGENTS.md` (retired types, replacing the warning about renaming) and "Events that could not be delivered" in README, including what stays unprotected; verify that both name the class that holds the retired types

## 3. Lease and start lock

- [x] 3.1 Add the migration `V3` with `platform.lease`, and `Lease`; test with PostgreSQL: free, held by another, renewed, expired, and two that ask at once
- [x] 3.2 Hold a session lock around `publishDefinitions`; test two application contexts that start at once on an empty database: both start, and each version exists once
- [x] 3.3 Let `PullRequestPoller` hold the lease for each round and each pull request; test with a second holder that nothing is polled, that an expired lease is taken over, and that a lost one ends the round
- [x] 3.4 Describe `Lease` and the start lock in the `AGENTS.md` of messaging and of the control plane, with the rule when a new sweep needs the lease; verify that every existing sweep fits the rule

## 4. Taking over workflows

- [x] 4.1 Write `AbandonedTransitions` (list, age, count, resume, give up) with unit tests on a mocked `DBOS` and a fixed clock, including a workflow without `startedAt` and one of another application version
- [x] 4.2 Let `FailedTransitions` list and retry cancelled workflows; extend `FailedTransitionsTest`
- [x] 4.3 Add the sweep and `asf.transitions.abandoned-after`, `max-takeovers` and `sweep-interval` to the control plane, each refused at zero or less; test the starts that must fail
- [x] 4.4 Test with PostgreSQL and the real DBOS: a workflow of an executor that does not exist is completed, one that is taken over while its step still runs takes effect once, and one that never ends is given up, listed and retried
- [x] 4.5 Change the default of the executor ID to the host name, and test that `ASF_EXECUTOR_ID` still wins
- [x] 4.6 Update the `AGENTS.md` of the orchestrator and of `asf-orchestrator-dbos`, "Transitions that failed" and the table of variables in README, and "Operating DBOS" in `project-structure-and-modules.md`; verify that `grep -rn ASF_EXECUTOR_ID` finds no text that still asks for a stable ID per replica

## 5. Gateways that ask again

- [x] 5.1 Let the tool gateway repeat the check of a run token and the admission of a call with an ID, as decision 9 says; test a refused connection, a 503, a refusal that is final, a call without an ID, and an admission whose answer was lost, which must not run the tool twice
- [x] 5.2 Do the same for the budget check of the LLM gateway, and test it; verify that no answer still means what it means today once the tries are used up
- [x] 5.3 Update the `AGENTS.md` of both gateways and "Tool calls" in README; verify that both say what an unknown outcome means

## 6. Two control planes end to end

- [x] 6.1 Let `Factory` run a second control plane with a port of its own, and add a TCP proxy that leaves out a dead one; verify that `DeliveryIT` passes unchanged with one
- [x] 6.2 Write `ReplicationIT`: work items run on two control planes, one is killed for good in the middle, all are delivered, and the database shows each stage started once, every run on its first attempt or with a reason that is not a tool call, and no workflow open
- [x] 6.3 In it, a pull request on `FakeGitHub`: with two replicas the number of polls stays that of one, and a review written after the polling replica was killed starts a round
- [x] 6.4 Describe both in `asf-e2e-tests/AGENTS.md`; verify with `scripts/verify.sh other-e2e`

## 7. Deployment

- [x] 7.1 Move the published ports to `compose.single.yaml`, add `compose.replicas.yaml` and the configuration of HAProxy, pinned by digest, remove `ASF_EXECUTOR_ID` from `compose.yaml`, and let `compose.sh` choose by `ASF_CONTROL_PLANES`, refusing what is not a positive number; verify with `deploy/compose.sh config` for 1 and 2 that one control plane gets the same ports and networks as before
- [x] 7.2 Teach `upgrade.sh` the number of control planes and raise its default wait to 240 seconds; verify in `UpgradeIT` that both old ones stop before a new one starts and that two run afterwards
- [x] 7.3 In `UpgradeIT`, also with two: remove one for good while intents run, and check that the API answers at the same address, that all intents end, and that the proxy has no secret and does not reach the database
- [x] 7.4 README: "Scaling" (how to choose replicas, what they cover on one host, what several machines need, what counts per replica, sign-in tries), "Networks", "Upgrade" and the variables; update `deploy/AGENTS.md`; verify that the commands run as written

## 8. Integration

- [x] 8.1 Update the root `AGENTS.md` and the "First slice" section of `project-structure-and-modules.md`
- [x] 8.2 Run `scripts/verify.sh all RecoveryIT`, `UpgradeIT` (`-Pupgrade`) and `openspec validate replicate-control-plane --strict`
