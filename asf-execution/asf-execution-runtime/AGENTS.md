# asf-execution-runtime

Spring Boot process, port 8083.

## Contents

- `ExecutionApplication`: wiring
- `LocaleCheck`: refuses to start without a UTF-8 locale
- `SandboxProperties`: `asf.sandbox.*`

## Rules

- Repositories come from `config/repositories.yaml` (`ASF_REPOSITORIES_FILE`).
- No database and no authentication: it listens on the local machine by default.

## Dependencies

- Uses: `asf-execution-rest-api`, `asf-execution-adapter-docker`
- Used by: `asf-e2e-tests` (test)

## Tests

`./mvnw test -pl asf-execution/asf-execution-runtime -am` (`LocaleCheckTest`); the rest is covered by `DeliveryIT` (`asf-e2e-tests`).
