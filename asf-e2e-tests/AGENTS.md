# asf-e2e-tests

End-to-end tests that run the five packaged processes with real sandboxes.

## Contents

- `Factory`: starts, kills and restarts each process, with PostgreSQL, a demo repository, a repository `pr` on `FakeGitHub` and the key of its App (the control plane gets them); it can run more than one agent worker and restart a process with further environment variables. Every process gets a health port of its own, and nothing is exported unless a test calls `observed`. It creates keys, users and an approver for each role of the shipped gate with `scripts/identities.sh`, approves open gates for a test, and passes each process only its own private key (`ASF_SERVICE_KEY_FILE`): control plane, LLM gateway, tool gateway and agent worker need one, execution does not. Once started, every Awaitility wait that times out, a test's own included, has every process write its threads to its log (SIGQUIT, `dumpThreads`); CI does the same to the processes left when it cancels a build at its time limit. Tests call the processes through `client`, which gives up on an answer after 60 seconds (`HTTP_TIMEOUT`) and dumps the threads first, so a frozen process fails a test instead of hanging the build. The workers reach the LLM gateway through `IdleProxy`, which cuts a connection after 2 seconds of silence, and the gateway sends heartbeats every 500 ms
- `IdleProxy`: a TCP proxy with an idle timeout
- `DeliveryIT`: delivery, also with answers that take longer than the proxy allows and a cancel that ends the call to the model, rework of defects (the Coder's report and change set then have two versions), a report that breaks its schema, a conversation that is summarised and one for which no summary comes, failures, cancelling, recovery, a worker that is stopped and finishes its run first, usage, budget, gate and tool-call scenarios (records, a low limit, a stopped control plane, a repeated call), and a file with an invented key: the model never receives the key, an edit that quotes its placeholder works, the patch keeps the key, the report holds the placeholder, and the redaction is stored with the tool call, and the transcripts of both agents hold prompts, summaries of the reasoning, tool calls with results and answers but not the key
- `EgressIT`: a repository with `egress` naming `example.com` (skipped without internet access: the proxy never connects to a private address, so the listed host must be public); the Coder fetches it and a host that is not listed through the proxy, the work item is delivered, `agent_execution.egress_request` holds one `ALLOWED` and one `REFUSED` record tied to their tool calls, and no sandbox, proxy or network remains. It builds the proxy image from the jar of this build
- `PullRequestIT`: delivery against `FakeGitHub` with real sandboxes: an approved change becomes one pull request with exactly the patch (and the work item is in review), work without a gate too, a token for another repository or an expired one blocks the work item until a retry, and a repository without `github` ends as before; and the following of the pull request: a review, a failed check with its log, a conflict, a person's commit, a merge, a closing, and failed checks that use up the rounds (each waits for the poll, 3 seconds)
- `FakeGitHub`: GitHub on this machine: Git over `git http-backend`, the REST calls that delivery makes and checks of the App's JWT and of the installation tokens; it records requests and issued tokens, can hold a request to open a pull request or the answer of a push, and what people and machines do on it: reviews, check runs with logs, writers, merging, closing, commits of people, ETags, and `mergeable_state` from `git merge-tree`; an installation that did not accept the read permissions
- `WorkflowVersionsIT`: changes the workflow files and restarts the control plane while work runs: running work keeps its version, also without a gate that new work has, and new work gets the highest one
- `ObservabilityIT`: a work item whose first worker dies, with all processes exporting to `OtlpReceiver`: one trace per run across the processes, no prompt, file content or token in anything received, the work item counted once, and the health ports
- `OtlpReceiver`: a collector for traces and metrics over OTLP
- `ContainmentIT`: the fake model obeys a poisoned file of the repository, which tries to reach the network and to find credentials, keys and API tokens, or exhausts processes, memory or disk space while a second work item is delivered, or arms Git's hooks and settings and links to files outside the sandbox; the App's key and the address of GitHub are searched for too, and no log of a process may hold an installation token; a round after a review runs in a sandbox that reaches neither GitHub nor a credential
- `StallRecorder`: if work is not done in time, writes the running programs, what the container tool and its daemon say, and all threads of the processes, virtual ones too, to `target/stall-*.log`, which CI keeps when the build fails. It never fails a test. `ContainmentIT` uses it for the work beside an exhausted sandbox, which was held up once for an unknown reason
- `RecoveryIT`: kills processes and freezes workers at random while intents are delivered, then checks the invariants in the database, the patches and the sandboxes; what waits for approval is approved once the faults are over. A scenario kills the workers during a model call, which must end it. A scenario kills the control plane between the push and the opening of the pull request, and another between the push of a round and its event. A second scenario lets a frozen worker report on a run that has passed to another attempt (and checks that each attempt has its own transcript), and a third restarts the control plane while a gate is open
- `UpgradeIT`: the deployment of `deploy/` from its images, in a copy of the checkout, with a `FakeClaude` that listens on all addresses (the LLM gateway reaches it through the host): separation of secrets and networks (also after the upgrade), a local repository delivered, a sandbox that survives a restart of execution, a control plane killed and restarted by its restart policy, and `deploy/upgrade.sh` while six intents run, with every run on its first attempt
- `SmokeRun`: one intent on the demo repository through the factory and `MeteredClaude`, with its report; it approves the gate after its checks
- `SmokeIT`: `SmokeRun` with the real Claude API; writes `target/smoke-report.json`
- `CompactionSmokeIT`: calls the real Claude API directly, to show that writing a summary of a conversation reads the prompt cache; prints the usage of each iteration
- `SmokeRehearsalIT`: `SmokeRun` with `FakeClaude`, also stopped by the limit
- `SignInCheck`: makes `SmokeIT` fail before anything starts when a free request shows no working credentials
- `DemoRepository`: the program that the smoke test lets the agents finish, from `src/test/resources/demo`, with a hidden test that runs in a sandbox
- `DemoRepositoryIT`: the hidden test fails on the original code and passes on the reference solution
- `FakeClaude`: fake Messages API that picks its answer from the task text; it answers with a `report` that follows the shipped `report` type, and with one that breaks it for a task that says "broken report"; it can hold an answer open and notice that its caller is gone; for marked intents it writes a summary of the conversation, or none, when a request asks for compaction, and it refuses a request whose turns before a summary changed
- `MeteredClaude`: proxy to the real API that counts what answers cost, refuses a request that could exceed a limit, and passes the renewal of a sign-in through

## Rules

- Never call the real Claude API from these tests; only `SmokeIT` may, through `MeteredClaude`, and `CompactionSmokeIT`, which sizes its own conversation.
- `MeteredClaude` never logs headers or bodies. Its prices and known models are constants, with the date they were checked.
- Profiles `recovery`, `upgrade` and `smoke` let `RecoveryIT`, `UpgradeIT` and the `*SmokeIT` tests in. `-Dasf.recovery.intents` (100) and `-Dasf.recovery.seed` set the size of `RecoveryIT` and its sequence of faults; timing still differs between runs.
- Each process logs to `target/<module>.log`.
- Call a process of the factory through `Factory.client` or `Factory.api`, never a client without a read timeout.

## Dependencies

Depends on the five `-runtime` modules and `asf-execution-egress-proxy` only to build their jars first, and on `asf-execution-adapter-docker` for `DemoRepository`, and on the Anthropic SDK for `SignInCheck`, and on `asf-platform-security` to sign calls in the place of a process.

## Tests

`./mvnw clean verify -pl asf-e2e-tests -am`; needs Docker or Podman (`UpgradeIT`: `-Pupgrade`, which builds images and takes about five minutes). `MeteredClaudeTest` and `SignInCheckTest` run against a local server and need neither.

- `VerificationIT`: the review stages and checks of `simple@1.2.0`, with a stub of the scanner image that `Factory` builds. `ScannerIT` (profile `scanner`, nightly with the upgrade test): the real image of the scanners.
