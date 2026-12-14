# Design

## Context

See proposal.md for the motivation. These facts shape the approach:

- Calls between processes go through `RestClient`s that the runtimes build and pass to the `*-client` classes. So the caller's side can be done in the runtimes alone.
- Only the agent worker calls the tool gateway, through MCP with the run token in `Authorization`. `McpEndpoint.authentication` already checks that token on every path.
- The agent worker has no web server and must not get one through a dependency.
- The control plane serves two audiences on one port: API users and three processes.
- Model calls take up to 30 minutes and tool calls up to 25, while the identity is checked only when a request arrives.
- `UsageRecorder` repeats a report after any error, so a refused report is not lost while the gateway runs. The admin server of DBOS is off by default.

The owner decided: processes sign their own tokens, API users have tokens from a configuration file, and there are two user roles.

## Goals / Non-Goals

**Goals:**

- Which caller may do what can be read in one place per process, and what is not listed there is refused.
- No additional server to run, locally or in tests.
- Sign-in with an identity provider can be added later without touching endpoints or rights.

**Non-Goals:**

- Binding a worker to its run. Any agent worker can still report on, or spend the budget of, any run; all workers share one identity and are trusted alike.
- Reloading keys or users without a restart.
- Protecting processes that run under the same account of one machine from each other: they can read each other's files.
- Authenticating the connection to PostgreSQL beyond its password.

## Decisions

### Processes sign short-lived tokens with their own key

Each calling process has a P-256 key pair. For each receiver it signs a JWT (`ES256`) and sends it as a bearer token:

| Claim | Value |
| --- | --- |
| `iss` | The caller: `control-plane`, `llm-gateway`, `tool-gateway` or `agent-worker` |
| `aud` | The receiver: `control-plane`, `llm-gateway` or `execution` |
| `iat`, `exp` | Now, and 5 minutes later |

A token is reused until one minute before it expires, so a run of any length always sends a valid one. The receiver accepts only `ES256`, looks up the keys of `iss`, and checks signature, `aud` and `exp`, with 60 seconds of tolerance for the clocks. The set of service names is an enum, so a new key file cannot invent a service.

Replicas of a process share its key. A public key file may hold several keys, which allows replacing a key without an outage.

Alternatives:

- **Mutual TLS.** Encrypts as well, but needs a certificate authority and renewals even locally, and the identity is lost where a proxy ends TLS.
- **Tokens of an identity provider.** Another server in every environment and test, and the factory stops with it.
- **Shared secrets.** Every receiver could impersonate its callers, and a leaked secret works until somebody replaces it.
- **Ed25519 keys.** Nimbus needs another library to sign with them.

### The tool gateway keeps the run token as its only check

A run token is given only to an authenticated agent worker, is valid only while the attempt holds its lease, and already decides which tools are allowed. A second token would need another header and protect nothing further. The tool gateway only gains a key for its own calls.

### API tokens are listed as hashes in a file

```yaml
users:
  - name: alice
    role: operator
    token-sha256: 9f86d0...
```

A token is `asf_` and 32 random bytes in hexadecimal. As for `RunToken`, plain SHA-256 is enough for a value this random. Hashes are compared in constant time. The prefix tells API tokens from JWTs, and lets secret scanners find them. Only the control plane reads the file. An empty list is valid; a missing file is not.

`name` becomes the requester of intents. It is text without a link to another table, so earlier intents keep their values.

Alternative: **users in the database.** Needs an API and a first administrator, and would be replaced by the identity provider.

### Spring Security checks, one table per process decides

Each listening runtime except the tool gateway has a `SecurityConfiguration` with its rules by method and path, ending in `anyRequest().denyAll()`:

| Process | Operations | Allowed to |
| --- | --- | --- |
| Control plane | `POST /runs/claim`, `PUT /runs/*/attempts/*/lease`, `POST /runs/*/attempts/*/succeeded`, `failed`, `defects-found` | `agent-worker` |
| | `POST /run-grants`, `PUT /runs/*/attempts/*/workspace` | `tool-gateway` |
| | `PUT /runs/*/model-calls/*`, `POST /runs/*/budget-checks` | `llm-gateway` |
| | `POST /intents`, `GET /repositories`, `GET /work-items/*` and its `changes`, `usage` and `budget`, `POST /work-items/*/answer`, `retry`, `cancel`, `pause`, `resume` | requester, operator |
| | `PUT /work-items/*/budget`, `GET /events/failed`, `POST /events/*/replay` | operator |
| LLM gateway | `POST /completions` | `agent-worker` |
| Execution | `POST /sandboxes`, `POST /sandboxes/*/*/commands` | `tool-gateway` |
| | `DELETE /sandboxes/*/*` | `control-plane`, `tool-gateway` |
| | `GET /repositories`, `GET /sandboxes/*/*/changes` | `control-plane` |

- The tool gateway may delete sandboxes because `Workspace` removes one that it created for an attempt that has ended meanwhile.
- A test compares the table with the mappings that Spring knows, so an endpoint without a rule fails the build instead of answering 403 in use.
- An unidentified caller gets 401, a known one without the right 403, both as `ProblemDetail`. An authenticated call to an unknown path gets 403 too.
- The internal dispatch to `/error` must stay permitted. Otherwise 400 and 404 of `ResponseStatusException` turn into 401 or 403.
- No sessions, no CSRF protection, no login page: every request carries its token in a header, and browsers do not send that by themselves.
- Refused calls are logged as `WARN` with method, path and caller. Only the token is left out.

`POST /intents` takes the requester from `java.security.Principal`, so `asf-work-management-rest-api` needs no Spring Security. `IntentRequest` loses `requester`; a body that still has it is accepted and the field ignored, as Jackson does with unknown fields here.

Alternatives:

- **Annotations on the controllers.** A forgotten one would leave an endpoint open to every authenticated caller, and nobody sees the whole picture.
- **A servlet filter of our own.** Less code to add, but path matching and deny-by-default are where such filters go wrong, and the identity provider would later need Spring Security anyway.

### Two platform modules

- `asf-platform-security`: service names, reading keys, issuing and verifying tokens, and a `ClientHttpRequestInterceptor` that adds the token for one receiver. It depends on Nimbus and `spring-web` only, so the agent worker can use it without getting a web server.
- `asf-platform-web`: what the three receiving runtimes share of Spring Security: turning a bearer token into an identity with its authorities, the answers 401 and 403, and the settings above. The users file is read in the control plane.

Modules with the rule `framework-free` use neither.

### Files and settings

| Variable | Process | Default |
| --- | --- | --- |
| `ASF_SERVICE_KEY_FILE` | All except execution, which calls nobody | `.asf/keys/<service>.key` |
| `ASF_SERVICE_PUBLIC_KEYS_DIR` | Control plane, LLM gateway, execution | `.asf/public-keys` with `<service>.pub` |
| `ASF_USERS_FILE` | Control plane | `.asf/users.yaml` |

Keys are PEM files as OpenSSL writes them (PKCS#8 and SPKI), which Java reads without a library. A receiver needs the public keys of the services in its table and does not start without one. It also reads those of other services if they are there, so that it answers them with 403 and names them in its log. `.asf/` is ignored by Git, so it never gets into the clone in a sandbox, even if the factory works on its own repository.

`scripts/identities.sh` needs only a shell and OpenSSL:

- `init` creates the key pairs and an empty users file, readable only by the owner, and leaves existing files alone.
- `add-user <name> <requester|operator>` adds a user and prints the token once.

### TLS is configuration, not code

Bearer tokens can be read on an unencrypted network. Between machines, either a proxy or the processes themselves end TLS: Spring Boot has `server.ssl.*`, clients take `https` URLs, and a private certificate authority is set with the trust store properties of Java, which `RestClient` and the MCP client both follow. The README describes it. `ASF_BIND_ADDRESS` keeps its default. A process that listens on another address without TLS logs a warning; it does not stop, because in a container behind a proxy this is right.

## Risks / Trade-offs

- [A copied token works for up to 6 minutes at its receiver] → TLS between machines; the short life and `aud` limit the damage.
- [Clocks more than a minute apart stop all calls] → The log says that the token is expired or not valid yet. The README asks for synchronised clocks.
- [A wrong key at the LLM gateway or the execution process fails runs, as these errors are not retried] → Missing keys stop the start. Wrong ones block the work with a reason that names the refusal, and it can be retried.
- [Revoking a user or key needs a restart] → Accepted until the identity provider; restarts lose no work.
- [Local use needs a setup step and a token in every command] → One script, and the README keeps the token in a variable.
- [The users file is edited by a script and by hand] → The control plane checks it completely at startup.

## Migration Plan

1. Run `scripts/identities.sh init` and add the users. Give each machine only its own private key and the public keys.
2. Upgrade the callers before their receivers, as old receivers ignore the tokens: agent workers, tool gateway, LLM gateway, control plane, execution.
3. From the upgrade of the control plane on, API users need their token.

The database and `dbos.application.version` stay the same, so no workflow has to finish first. To go back, replace the processes in the opposite order; the old releases ignore tokens and files, but need `requester` in the body again.
