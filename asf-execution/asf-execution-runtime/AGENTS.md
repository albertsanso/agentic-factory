# asf-execution-runtime

Spring Boot process, port 8083.

## Contents

- `ExecutionApplication`: wiring
- `LocaleCheck`: refuses to start without a UTF-8 locale
- `SandboxProperties`: `asf.sandbox.*`; `egress` of each repository is a list of `host` or `host:port`, and `egress-proxy-image` (`ASF_SANDBOX_EGRESS_PROXY_IMAGE`) names the proxy image; it refuses to start if a repository has `egress` and no image is set
- `asf.sandbox.max-preview-lifetime` (`ASF_SANDBOX_MAX_PREVIEW_LIFETIME`, `24h`): the longest that a sandbox of a preview lives; `egress-proxy-image` is also the image of the door
- `SecurityConfiguration`: which service may do what
- `asf.max-change-size` (`ASF_MAX_CHANGE_SIZE`, default `20MB`, 1 KB to 100 MB, else it does not start): the largest change that is taken from a sandbox; set it like the control plane

## Rules

- `asf.sandbox.platform` (`ASF_SANDBOX_PLATFORM`) is `container-tool` by default, or `kubernetes`, which needs `asf.sandbox.kubernetes.kubeconfig` (`ASF_SANDBOX_KUBECONFIG`) and `kubectl`; also `namespace`, `runtime-class`, `runtime-class-egress`, `cpu-request`, `start-timeout`. With the cluster the process starts nothing with the container tool, `shared-kernel` stops it, and `processes` has no effect. Readiness then asks the cluster for the pods of the namespace.
- `asf.sandbox.isolation` (`ASF_SANDBOX_ISOLATION`) is `own-kernel` by default, with the runtime `asf.sandbox.runtime` (`ASF_SANDBOX_RUNTIME`, `runsc`; `asf-runsc` with rootless Podman). `shared-kernel` is for development and logs a warning at each start.
- A repository without `egress` has sandboxes with no network. `POST /sandboxes/*/*/egress` takes the proxy records not yet returned; only the control plane may call it.
- `TracedContainerRuntime` adds the span of each sandbox command: exit code and output size, never command or output.
- Health is on `ASF_MANAGEMENT_PORT` (9083) without a token; ready while the container tool, or the cluster, answers.
- Repositories come from `config/repositories.yaml` (`ASF_REPOSITORIES_FILE`). It ignores their `github` and `base`, which only the control plane reads, and it never gets credentials of GitHub.
- No database. It listens on the local machine by default.
- It calls no other process, so it has no private key. It checks its callers with the public keys in `ASF_SERVICE_PUBLIC_KEYS_DIR` (`.asf/public-keys`, at least `control-plane.pub` and `tool-gateway.pub`) and does not start without them.
- A new endpoint needs a rule in `SecurityConfiguration` and in the table of `SecurityConfigurationTest`.

## Dependencies

- Uses: `asf-execution-rest-api`, `asf-execution-adapter-docker`, `asf-execution-adapter-kubernetes`, `asf-platform-web`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-execution/asf-execution-runtime -am` (`LocaleCheckTest`; `ReadinessTest` and `ClusterReadinessTest`; `SandboxPropertiesTest`: it ignores `github` and `base`; `SecurityConfigurationTest`: who may call it, without creating containers; `SandboxChangesOverHttpTest`: client and controller with patches as bytes; `ApplicationOverHttpTest`: requests to an application, streamed; `ChangeSizeSettingsTest`); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).

- `asf.sandbox.scanner-image` and `scanner-egress` configure sandboxes of purpose `SCAN`. Only the control plane may create one; the tool gateway creates sandboxes for work only.
