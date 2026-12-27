# asf-execution-egress-proxy

The proxy that gives a sandbox its allowed network destinations. One runs next to each sandbox of a repository with an `egress` list, in its own container (image `asf/egress-proxy`), and ends with the sandbox's lifetime.

## Contents

- `EgressProxy`: accepts `CONNECT host:port` only, checks the allow-list and the resolved address, tunnels the bytes, writes one JSON line per decision to standard output (`sequence`, `time`, `host`, `port`, `decision` `ALLOWED`/`REFUSED`, `reason` `LISTED`/`NOT_LISTED`/`PRIVATE_ADDRESS`/`NOT_CONNECT`/`UNRESOLVED`)
- `EgressProxyMain`: `java -jar ... [--witness=<port>] <port> <lifetime seconds> [host[:port]]...`, and `java -jar ... check <proxy host> <port> <witness port> <node host> <node port>`
- `NetworkCheck`: the second command, run in a sandbox on a cluster before its repository enters: the proxy answers, and neither the witness port of the same proxy nor a port of the node does

## Rules

- Plain Java, no framework: the Enforcer rule applies.
- Never open TLS and never read tunnelled bytes. Plain HTTP requests are refused.
- Private addresses are always refused, listed or not: loopback, private, link-local, unique-local, carrier-grade NAT, multicast, unspecified. The proxy connects to the address it checked, never to a second lookup.
- Hosts are exact names (no wildcards); the port defaults to 443.
- The JSON lines are a contract with `ProxyRecords` (`asf-execution-adapter-process`); change them together.
- The check retries until it finds everything as it should be, for 30 seconds: kind's plugin lets the traffic of a new pod pass for a moment.
- The check tests what must fail only after the proxy answered, and the witness is the process that answers, so that neither a rule that has not arrived nor a listener that is down passes for a block.

## Dependencies

- Uses: nothing
- Used by: `deploy` (image `asf/egress-proxy`)

## Tests

`./mvnw test -pl asf-execution/asf-execution-egress-proxy -am` (`EgressProxyTest`, against a local echo server; `NetworkCheckTest`).
