# Tasks

Read the `java-ddd-toolkit` skill and the `AGENTS.md` of each module before changing it. All five processes change their contracts together (see design.md - Migration Plan).

## 1. The tool catalogue

- [x] 1.1 Create `asf-tool-gateway-api` (depending only on the kernel) with the names of the tools and of their arguments, add it to the Enforcer rule, the parent `pom.xml`, `asf-tool-gateway/AGENTS.md` and the module's own `AGENTS.md`, and verify with `./mvnw verify -pl asf-tool-gateway/asf-tool-gateway-api -am` that the Enforcer rule passes
- [x] 1.2 Make `ToolGateway` refuse to start when the tools it is given differ from the catalogue in a name or an argument, drop its checks of roles and rules against its tools, update the `AGENTS.md` of core, and verify in `ToolGatewayTest` that a missing, extra or renamed tool or argument stops it and that the shipped tools pass

## 2. Agent definitions are published by the control plane

- [x] 2.1 Add the agent version (role, version, prompt, model, effort, tools, limit, rules, content hash), its comparison by number, and `PublishAgentVersionsCommand` with its handler and the port of its repository to `asf-agent-execution-core`, checking each definition against the catalogue; update its `AGENTS.md`; and verify with handler tests that versions compare as numbers, an unknown tool, an unknown argument of a rule, a missing prompt or model, an unknown key and a malformed version are each rejected with the folder named and nothing published, a published version with changed content is rejected, and an unchanged one is not published again
- [x] 2.2 Add a reader of `config/agents/<role>/<version>/agent.yaml` and `prompt.md` to the control plane, built from `ToolPolicyFiles` with `model` and `effort` added, the next migration of `agent_execution` for the versions, and the repository in `persistence.agentversion`; publish at startup before the workflows; update the `AGENTS.md` of the changed modules; and verify in a control-plane test like `WorkflowPublicationTest` that the shipped definitions publish, an invalid folder stops the start, and a removed folder leaves its version in the database
- [x] 2.3 Move `config/agents/coder` and `tester` to `<role>/1.0.0/`, renaming `tools.yaml` to `agent.yaml` and adding the model and effort of today's `ASF_LLM_MODEL` and `ASF_LLM_EFFORT` defaults, and verify that the control plane starts with them and publishes `coder@1.0.0` and `tester@1.0.0`
- [x] 2.4 Make `WorkflowConfiguration` take the known roles from the published agent versions instead of the folder names, and verify in `WorkflowPublicationTest` that a workflow naming a role without a version stops the start, naming the workflow and the role
- [x] 2.5 Refuse to publish a version whose model has no price: the control plane reads the model names of the price list (`ASF_MODEL_PRICES_FILE`), update the README and the `AGENTS.md` of the changed modules, and verify with a handler test and in `AgentPublicationTest` that such a definition stops the start and nothing is published

## 3. Work items pin their versions

- [x] 3.1 Add the pin `(workItemId, role) -> version` and the version to `Run`, and in `RequestRunCommandHandler` reuse the pin or, for the first run of a role, pin the highest published version in the same transaction as the run; update the `AGENTS.md`; and verify with handler tests that the first run takes the highest version, a later run and a repeated request reuse the pin after a new version is published, and attempts keep the run's version
- [x] 3.2 Add the pins and the run's version to the migration, with the backfill that pins every work item that has runs to `1.0.0` of each role it ran and sets `1.0.0` on existing runs, and the mappers in `persistence.run` and `persistence.agentpin`; and verify with a migration test on a database holding runs from before that they are pinned to `1.0.0`
- [x] 3.3 Show the role and version of each run, and the pins of the work item, in the usage report of a work item (`UsageController`, `RunCosts`), update the README's description of that report, and verify in `FirstSliceTest` that a work item started before a new version shows the version it used

## 4. Each process gets its part of the version

- [x] 4.1 Add the prompt to `AgentTask` in `ClaimedRun`, use it in the worker in place of `AgentPrompts` and remove `PromptDirectory` and the worker's `agents-dir`; update the `AGENTS.md` of the worker modules; and verify with a worker test that the agent loop sends the prompt from the claim
- [x] 4.2 Add the tools, limit and rules of the run's version to `RunGrant`, make the tool gateway's policy decisions and `tools/list` use the grant instead of `ToolPolicy` by role, remove `ToolPolicyFiles` and the tool gateway's `agents-dir`, move the rule tests of `ToolPolicyFilesTest` to the control plane's reader; update the `AGENTS.md` of the tool-gateway modules; and verify in `ToolGatewayTest` and the MCP endpoint test that two runs of one role with different versions see and may call different tools, and that the limit and rules come from the grant
- [x] 4.3 Add the model and effort of the run's version to the answer of the budget check (the governance endpoint fills them from `asf-agent-execution-api`), keep them per run in `RunAllowance` next to the remembered allowance, make `CompleteConversationCommandHandler` route each call by them with `maxOutputTokens` from gateway configuration, and remove `ASF_LLM_MODEL` and `ASF_LLM_EFFORT`; update the `AGENTS.md` of the LLM-gateway and governance modules; and verify with handler tests that runs of two versions with different models call different models, that a run keeps its route while the control plane is unreachable, and that the metered model is the routed one

## 5. End to end

- [x] 5.1 Adapt `Factory` to the new `config/agents` layout and to the removed settings, and verify that `DeliveryIT` passes unchanged with the shipped `1.0.0` versions
- [x] 5.2 Verify in `DeliveryIT` that after a new version of the Coder is added and only the control plane is restarted while the Tester finds defects, the rework round still uses the first version in the worker, the tool gateway and the LLM gateway, and a new intent gets the new version with its own model in `FakeClaude`
- [x] 5.3 Verify in `DeliveryIT` that removing the newest folder and restarting the control plane gives new intents the version below, while a work item pinned to the removed version finishes with it

## 6. Documentation

- [x] 6.1 Describe in the README the folder layout, the keys of `agent.yaml` with an example, how to publish, compare and roll back a version, the removed settings in the table of environment variables, and the upgrade that deploys all five processes together; and verify that the example parses with the control plane's reader
- [x] 6.2 Update the root `AGENTS.md` (agent roles as versioned configuration read by the control plane, the new module in the index), `asf-agent-execution/AGENTS.md` for the registry and pins, and `docs/requirements/project-structure-and-modules.md` where it describes how agents are configured; and verify with `grep` that no document still says that the worker or the tool gateway reads `config/agents`, apart from the original overview

## 7. Final check

- [x] 7.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass

## Workflow follow-up

- Archive the change after review and sync `agent-registry` into `openspec/specs/`.
- Trim `route-models-by-role` to the second provider and failover; `evaluate-agents` can then choose versions other than the highest.
