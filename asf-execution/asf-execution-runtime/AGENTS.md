# asf-execution-runtime

Spring Boot process, port 8083.

## Contents

- `ExecutionApplication`: wiring
- `LocaleCheck`: refuses to start without a UTF-8 locale
- `SandboxProperties`: `asf.sandbox.*`; `egress` of each repository is a list of `host` or `host:port`, and `egress-proxy-image` (`ASF_SANDBOX_EGRESS_PROXY_IMAGE`) names the proxy image; it refuses to start if a repository has `egress` and no image is set
- `SecurityConfiguration`: which service may do what
- `asf.max-change-size` (`ASF_MAX_CHANGE_SIZE`, default `20MB`, 1 KB to 100 MB, else it does not start): the largest change that is taken from a sandbox; set it like the control plane

## Rules

- `asf.sandbox.isolation` (`ASF_SANDBOX_ISOLATION`) is `own-kernel` by default, with the runtime `asf.sandbox.runtime` (`ASF_SANDBOX_RUNTIME`, `runsc`; `asf-runsc` with rootless Podman). `shared-kernel` is for development and logs a warning at each start.
- A repository without `egress` has sandboxes with no network. `POST /sandboxes/*/*/egress` takes the proxy records not yet returned; only the control plane may call it.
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

`./mvnw test -pl asf-execution/asf-execution-runtime -am` (`LocaleCheckTest`; `SandboxPropertiesTest`: it ignores `github` and `base`; `SecurityConfigurationTest`: who may call it, without creating containers; `SandboxChangesOverHttpTest`: client and controller with patches as bytes; `ChangeSizeSettingsTest`); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).

- `asf.sandbox.scanner-image` and `scanner-egress` configure sandboxes of purpose `SCAN`. Only the control plane may create one; the tool gateway creates sandboxes for work only.
