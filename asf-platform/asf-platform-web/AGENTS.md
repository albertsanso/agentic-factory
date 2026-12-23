# asf-platform-web

What the receiving runtimes share of Spring Security: a bearer token becomes a caller with authorities, checked against the rules of the process.

## Contents

- `TokenSecurity`: the filter chain. A runtime imports it and defines a `TokenAuthenticator` and `AccessRules`.
- `AccessRules`: the rules of one process, by method and path
- `TokenAuthenticator`, `Caller`: who holds a token
- `CredentialSource`: where a request carries its credential; `BearerToken`, the default, reads the header `Authorization`. Only the control plane defines another one (`asf-platform-portal`)
- `ChangeSizeLimit`: the bounds of `asf.max-change-size`, for execution and the control plane
- `ServiceCallers`: the other processes, by their signed tokens; `authority(service)` is what a rule names

## Rules

- Deny by default: `TokenSecurity` ends every chain with `anyRequest().denyAll()`. A new endpoint needs a rule, and the test of each runtime that compares the rules with the mappings.
- 401 for an unidentified caller and 403 for one without the right, both as `ProblemDetail`. The error dispatch stays permitted.
- Refused calls are logged with method, path and caller, never with the token.
- No sessions, CSRF protection or login page. A `CredentialSource` that accepts what a browser sends by itself must refuse what another site could make it send.
- The users of the public API are read by the control plane, not here.

## Dependencies

- Uses: `asf-platform-security`
- Used by: `asf-platform-portal`, the runtimes of the control plane, LLM gateway and execution. Not the tool gateway, whose only check is the run token.

## Tests

`./mvnw test -pl asf-platform/asf-platform-web -am` (`TokenSecurityTest`).
