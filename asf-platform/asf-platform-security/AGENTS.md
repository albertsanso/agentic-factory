# asf-platform-security

Identities of the processes: keys, short-lived tokens, and sending one with every call.

## Contents

- `ServiceName`: the fixed set of processes
- `PemKeys`: reads P-256 keys from PEM files; a public key file may hold several keys
- `TokenIssuer`, `TokenVerifier`: JWTs signed with `ES256`, valid for 5 minutes, for one receiver (`iss`, `aud`, `iat`, `exp`); 60 seconds of tolerance for clocks
- `PasswordHash`: what is stored of the password of a person, as the script writes it, and its slow check
- `BearerTokenInterceptor`: adds the token for one receiver to a `RestClient`
- `RepeatedCall`: up to three tries of a call to another process whose connection failed or that answered 502, 503 or 504, as another replica may answer. Not after a read timeout, and only for what the receiver can safely get twice
- `Exposure`: the warning for a process that listens beyond this machine without TLS
- `KeyFileException`, `InvalidTokenException`

`scripts/identities.sh` creates the keys and API tokens that these classes and the control plane read. `set-password` reads a password from the terminal or its input, never from an argument, and stores its hash; change it together with `PasswordHash`. `add-user` takes `--github <login>`, the login that an approver has on GitHub.

## Rules

- No web server and no Spring Security: the agent worker uses this module. Depends on Nimbus and `spring-web` only.
- Messages and `toString` never contain a token, a password or a key.
- `TokenIssuer` and `TokenVerifier` initialize Nimbus in their constructors (`NimbusWarmUp`), on the thread that wires the process. Left to the first requests, several virtual threads initialize its classes at once, every carrier ends up pinned and the process freezes at startup.
- The spec is `openspec/specs/service-authentication`.

## Dependencies

- Uses: nothing in this project
- Used by: `asf-platform-web`, `asf-agent-execution-client`, `asf-governance-client`, the runtimes of the control plane, LLM gateway, tool gateway, execution and agent worker

## Tests

`./mvnw test -pl asf-platform/asf-platform-security -am`. `IdentitiesScriptTest` runs the script and needs OpenSSL.
