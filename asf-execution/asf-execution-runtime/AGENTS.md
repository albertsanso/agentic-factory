# asf-execution-runtime

Spring Boot process, port 8083.

## Contents

- `ExecutionApplication`: wiring
- `LocaleCheck`: refuses to start without a UTF-8 locale
- `SandboxProperties`: `asf.sandbox.*`
- `SecurityConfiguration`: which service may do what

## Rules

- `TracedContainerRuntime` adds the span of each sandbox command: exit code and output size, never command or output.
- Health is on `ASF_MANAGEMENT_PORT` (9083) without a token; ready while the container tool answers.
- Repositories come from `config/repositories.yaml` (`ASF_REPOSITORIES_FILE`). It ignores their `github` and `base`, which only the control plane reads, and it never gets credentials of GitHub.
- No database. It listens on the local machine by default.
- It calls no other process, so it has no private key. It checks its callers with the public keys in `ASF_SERVICE_PUBLIC_KEYS_DIR` (`.asf/public-keys`, at least `control-plane.pub` and `tool-gateway.pub`) and does not start without them.
- A new endpoint needs a rule in `SecurityConfiguration` and in the table of `SecurityConfigurationTest`.

## Dependencies

- Uses: `asf-execution-rest-api`, `asf-execution-adapter-docker`, `asf-platform-web`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-execution/asf-execution-runtime -am` (`LocaleCheckTest`; `SandboxPropertiesTest`: it ignores `github` and `base`; `SecurityConfigurationTest`: who may call it, without creating containers); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
