# asf-platform-security

Identities of the processes: keys, short-lived tokens, and sending one with every call.

## Contents

- `ServiceName`: the fixed set of processes
- `PemKeys`: reads P-256 keys from PEM files; a public key file may hold several keys
- `TokenIssuer`, `TokenVerifier`: JWTs signed with `ES256`, valid for 5 minutes, for one receiver (`iss`, `aud`, `iat`, `exp`); 60 seconds of tolerance for clocks
- `BearerTokenInterceptor`: adds the token for one receiver to a `RestClient`
- `Exposure`: the warning for a process that listens beyond this machine without TLS
- `KeyFileException`, `InvalidTokenException`

`scripts/identities.sh` creates the keys and API tokens that these classes and the control plane read. `add-user` takes `--github <login>`, the login that an approver has on GitHub.

## Rules

- No web server and no Spring Security: the agent worker uses this module. Depends on Nimbus and `spring-web` only.
- Messages and `toString` never contain a token or a key.
- The spec is `openspec/specs/service-authentication`.

## Dependencies

- Uses: nothing in this project
- Used by: `asf-platform-web`, the runtimes of the control plane, LLM gateway, tool gateway, execution and agent worker

## Tests

`./mvnw test -pl asf-platform/asf-platform-security -am`. `IdentitiesScriptTest` runs the script and needs OpenSSL.
