# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it.

## 1. Spike

**Parked (2026-12-17):** the owner has no Bedrock or Vertex account yet, so 1.2 and 1.3 cannot be answered; with the Anthropic API alone the spike only shows that its features work and that a conversation replays on its own host. Resume with an account on one cloud host at least: run `spike/` as its README says. Do not start group 2 before.

Record each answer in design.md under "Spike results". Stop after this group if 1.2 or 1.3 contradicts the design, and update the change first.

- [x] 1.1 Check in SDK 3.21.0 how Bedrock and Vertex AI are reached: whether they plug into `AnthropicClient`, which artifacts they need, how they authenticate and how they name models; verify that design.md states each answer and the class or artifact it comes from
- [ ] 1.2 **(owner)** Replay a conversation with thinking blocks, their signatures and tool-use IDs, answered by one host, on each other host, in both directions; this makes billed calls with the owner's cloud accounts; verify that design.md states for each pair whether it replayed
- [ ] 1.3 **(owner)** Call each host with each feature of `AnthropicModelProvider.params()` (top-level cache control, effort, JSON output format, eager input streaming, server-side fallback); verify that design.md has a table of hosts and features, and says which hosts qualify for failover

## 2. Hosts in the gateway

- [ ] 2.1 Add `config/model-hosts.yaml` (per host: name, backend, its name for each model, the features it lacks; no credentials), with `anthropic` as the only shipped host, and read it in the gateway runtime (`ASF_MODEL_HOSTS_FILE`); update the README and `AGENTS.md`; and verify with a test that the shipped file reads and that an unknown backend, an unknown feature and a duplicate name stop the start
- [ ] 2.2 Make `AnthropicModelProvider` take its host: send the host's name for the model, leave out the features the host lacks, and report usage under the Anthropic model name and the host; verify in `AnthropicModelProviderTest` the parameters sent for a host with and without each feature
- [ ] 2.3 Build one client and provider per configured host, with each cloud backend's credentials read from the gateway's environment, and report readiness per host; update the README's environment variables and the `AGENTS.md`; and verify with `CredentialsTest` that a configured host without credentials is not ready, and that with `anthropic` alone readiness is as before

## 3. Failover

- [ ] 3.1 Let `ModelFailure` say whether another host may succeed, apart from whether the call may be retried: true for server errors, connection errors and broken-off answers, false for a rate limit and for rejected requests; verify each case in `AnthropicModelProviderTest`
- [ ] 3.2 Add the ordered hosts to `ModelRoute` and `FailoverModelProvider` to core: try them in order, skip a host that does not serve the model, stop on a failure that no other host may avoid, throw a retryable failure when all fail, and keep the usage of every host tried in the answer or the failure; update the core `AGENTS.md`; and verify with unit tests each scenario of "Calls fail over between hosts" and "Model not served by a host"
- [ ] 3.3 Wire `FailoverModelProvider` in the gateway with a traced provider per host, the span naming the host; verify with `./mvnw verify -pl asf-llm-gateway/asf-llm-gateway-runtime -am` and a test that a failed and a successful host each leave a span

## 4. Usage and prices per host

- [ ] 4.1 Give `model-prices.yaml` optional prices per host under a model, falling back to the general price, in `PriceList` and `ModelPriceFiles`, and check that the control plane's reading of the model names still works; update the file's comment; and verify in `PriceListTest` a host price, the fallback and a model without a price
- [ ] 4.2 Carry the host from `TokenUsage` through `ModelCallUsage`, `ModelUsage` and `ModelUsageRecorded` to a new column of `agent_execution` (existing rows: `anthropic`) and the usage report; update the README and the `AGENTS.md`; and verify with a migration test on rows from before, `RecordModelCallCommandHandlerTest` and `FirstSliceTest` that the report names the host

## 5. Host policy of repositories

- [ ] 5.1 Read an optional ordered `hosts` list per repository in the control plane, check it against `model-hosts.yaml`, and refuse to start on an unknown or repeated name; update `config/repositories.yaml`'s comment and the `AGENTS.md`; and verify in a control-plane test that the error names the repository and the host
- [ ] 5.2 Add the hosts of the run's repository to the answer of the budget check (empty or absent means `anthropic`), keep them per run in `RunAllowance` and put them in `ModelRoute`; update the `AGENTS.md` of governance and the LLM gateway; and verify with tests that two repositories route differently, that a run keeps its hosts while the control plane is unreachable, and that a host that is not allowed is never called

## 6. End to end

- [ ] 6.1 Add a second `FakeClaude` host to `Factory` and verify in `DeliveryIT` that with the first host failing, one attempt delivers in the same sandbox, the usage names the second host, and a repository without that host gets an error and sends it nothing
- [ ] 6.2 Describe in the README how to add a cloud host, its credentials, the host list of a repository and what happens on a rate limit, and update the root `AGENTS.md` and `docs/requirements/project-structure-and-modules.md`; verify that the documented configuration example reads with the gateway's reader
- [ ] 6.3 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass

## Workflow follow-up

- Archive the change after review and sync `model-routing` and `model-usage-metering` into `openspec/specs/`.
