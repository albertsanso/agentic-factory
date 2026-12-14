# Tasks

## 1. Tokens and keys

- [x] 1.1 Add the module `asf-platform-security` with the service names, the reading of PEM keys, and issuing and verifying of tokens as in design.md, and verify with unit tests: a token of a registered key is accepted; one with another key, another `aud`, an unknown `iss`, another algorithm or none, or past its expiry and tolerance is refused; a public key file with two keys accepts both; a missing or unreadable file is reported with its name
- [x] 1.2 Add the `ClientHttpRequestInterceptor` for one receiver, and verify with a test against a local server and a controlled clock that it sends a bearer token, reuses it, and replaces it one minute before it expires, also with parallel calls
- [x] 1.3 Add `scripts/identities.sh` with `init` and `add-user`, and `.asf/` to `.gitignore`, and verify with a test in `asf-platform-security` that the keys it creates can be read and used, that files are readable only by their owner, that a second `init` changes nothing, and that the hash in the users file is that of the printed token
- [x] 1.4 Write the `AGENTS.md` of the module and update that of `asf-platform`, and verify with `./mvnw dependency:tree` that the module brings no web server

## 2. Callers send their identity

- [x] 2.1 Use the interceptor in every `RestClient` of the control plane, the LLM gateway, the tool gateway and the agent worker, with `ASF_SERVICE_KEY_FILE`, and verify with a test per runtime that it does not start without its key and names the file
- [x] 2.2 Let `Factory` create keys and users in its directory and pass each process only its own private key, and verify that `DeliveryIT` passes while receivers do not check yet, which also shows that callers can be upgraded first
- [x] 2.3 Update the `AGENTS.md` of the four runtimes and of `asf-e2e-tests`, and verify that each names the key it needs

## 3. LLM gateway and execution check callers

- [x] 3.1 Add the module `asf-platform-web` with the shared Spring Security setup, its `AGENTS.md` and its line in that of `asf-platform`, and verify with tests on a small controller: 401 and 403 as `ProblemDetail`; a path without a rule is refused; 400 and 404 of the controller stay as they are; the log of a refused call names the caller and not the token
- [x] 3.2 Add the rules of the LLM gateway and `ASF_SERVICE_PUBLIC_KEYS_DIR`, and verify with a test that only the agent worker can complete a conversation, that every mapping has a rule, and that the gateway does not start without the public key of the worker
- [x] 3.3 Add the rules of the execution process, and verify with a test that each operation is open only to the services in the table of design.md, that the agent worker gets 403 for all of them, and that every mapping has a rule
- [x] 3.4 Adapt the calls of `DeliveryIT` that reach the LLM gateway directly, replace the remarks on missing authentication in both `application.yaml` and `AGENTS.md`, and verify that `DeliveryIT` passes

## 4. Control plane checks callers and users

- [x] 4.1 Read and check `ASF_USERS_FILE` in the control plane, and verify with unit tests that a missing file, an unknown role, a repeated name or token, a blank name and a malformed hash are reported with the entry, and that an empty list is accepted
- [x] 4.2 Take the requester from `Principal` in `WorkItemController` and remove it from `IntentRequest`, add the rules of the control plane, let `FirstSliceTest` call with the right identities, and verify there: an intent that names another requester is stored under the user's name; every operation of the table answers the allowed callers and gives 403 to all others; calls without or with an unknown token get 401 and change nothing; every mapping has a rule
- [x] 4.3 Give the end-to-end tests API tokens and let `ContainmentIT` search the sandbox for the keys, tokens and their paths, and verify that all of `asf-e2e-tests` passes, including `RecoveryIT` with `-Precovery` and `SmokeRehearsalIT`, without starting `SmokeIT`
- [x] 4.4 Update the `AGENTS.md` of `asf-work-management-rest-api` and `asf-control-plane-runtime` and the remark in its `application.yaml`, and verify that no file outside `openspec/` still says that the APIs have no authentication, apart from those of group 5

## 5. Run it safely

- [x] 5.1 Log a warning when a process listens on another address than loopback without TLS, and verify with a test for loopback, another address, and another address with TLS
- [x] 5.2 Document in the README the setup step before "Run", the token in every `curl` command, roles and users, replacing a key, TLS and synchronised clocks, the new variables, and the upgrade order, and correct "What the sandbox protects against"; verify by following it from an empty `.asf/` up to a submitted intent, with the fake Claude endpoint of the tests
- [x] 5.3 Verify the TLS instructions by hand: run the control plane and the execution process with a certificate of a private authority, and check that an intent gets through intake and an agent worker can claim its run
- [x] 5.4 Update "First slice" in `docs/requirements/project-structure-and-modules.md`, the architecture section and the table of processes in the root `AGENTS.md`, and add to the proposal of `add-web-portal` that sign-in with an identity provider, and the choice of one, belong to it; verify that the number of modules in the document matches the build

## 6. Final check

- [x] 6.1 Run `./mvnw clean verify -Precovery` and `openspec validate --all --strict`, and verify that both pass
