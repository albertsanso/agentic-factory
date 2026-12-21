# asf-execution-egress-proxy

The proxy that gives a sandbox its allowed network destinations. One runs next to each sandbox of a repository with an `egress` list, in its own container (image `asf/egress-proxy`), and ends with the sandbox's lifetime.

## Contents

- `EgressProxy`: accepts `CONNECT host:port` only, checks the allow-list and the resolved address, tunnels the bytes, writes one JSON line per decision to standard output (`sequence`, `time`, `host`, `port`, `decision` `ALLOWED`/`REFUSED`, `reason` `LISTED`/`NOT_LISTED`/`PRIVATE_ADDRESS`/`NOT_CONNECT`/`UNRESOLVED`)
- `EgressProxyMain`: `java -jar ... <port> <lifetime seconds> [host[:port]]...`

## Rules

- Plain Java, no framework: the Enforcer rule applies.
- Never open TLS and never read tunnelled bytes. Plain HTTP requests are refused.
- Private addresses are always refused, listed or not: loopback, private, link-local, unique-local, carrier-grade NAT, multicast, unspecified. The proxy connects to the address it checked, never to a second lookup.
- Hosts are exact names (no wildcards); the port defaults to 443.
- The JSON lines are a contract with `DockerRuntime.egress`; change them together.

## Dependencies

- Uses: nothing
- Used by: `deploy` (image `asf/egress-proxy`)

## Tests

`./mvnw test -pl asf-execution/asf-execution-egress-proxy -am` (`EgressProxyTest`, against a local echo server).
