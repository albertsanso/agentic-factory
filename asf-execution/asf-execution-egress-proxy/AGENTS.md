# asf-execution-egress-proxy

The two programs that stand between a sandbox and the network, in one jar (image `asf/egress-proxy`), each in a container of its own beside the sandbox: the proxy, the only way out of a sandbox of a repository with an `egress` list, and the door, the only way in to the application of a preview. Both end with the sandbox's lifetime.

## Contents

- `EgressProxy`: accepts `CONNECT host:port` only, checks the allow-list and the resolved address, tunnels the bytes, writes one JSON line per decision to standard output (`sequence`, `time`, `host`, `port`, `decision` `ALLOWED`/`REFUSED`, `reason` `LISTED`/`NOT_LISTED`/`PRIVATE_ADDRESS`/`NOT_CONNECT`/`UNRESOLVED`)
- `EgressProxyMain`: `java -jar ... [--witness=<port>] <port> <lifetime seconds> [host[:port]]...`, and `java -jar ... check <proxy host> <port> <witness port> <node host> <node port>`
- `Door`: `java -jar ... door <application host> <port>`, which passes requests from its standard input to the application and writes the answers to its standard output, until the input ends. It speaks HTTP/1.1 by itself, one connection for each request
- `Frames`: what the door and the execution service say to each other; used by `asf-execution-adapter-process` too
- `NetworkCheck`: the command `check`, run in a sandbox on a cluster before its repository enters: the proxy answers, and neither the witness port of the same proxy nor a port of the node does

## Rules

- Plain Java, no framework: the Enforcer rule applies.
- Never open TLS and never read tunnelled bytes. Plain HTTP requests are refused.
- Private addresses are always refused, listed or not: loopback, private, link-local, unique-local, carrier-grade NAT, multicast, unspecified. The proxy connects to the address it checked, never to a second lookup.
- Hosts are exact names (no wildcards); the port defaults to 443.
- The JSON lines are a contract with `ProxyRecords` (`asf-execution-adapter-process`); change them together.
- The check retries until it finds everything as it should be, for 30 seconds: kind's plugin lets the traffic of a new pod pass for a moment.
- The check tests what must fail only after the proxy answered, and the witness is the process that answers, so that neither a rule that has not arrived nor a listener that is down passes for a block.

## The door

- The frames are a contract with `DoorChannel` (`asf-execution-adapter-process`): a frame is its length in four bytes, a type, the number of the request and a payload, and never more than 128 KB. To the door: `REQUEST` (method, path, headers, length of the body), `DATA`, `END`, `CREDIT`, `CANCEL`. From the door: `HEAD`, `DATA`, `END`, or `ERROR` at any point. `Type` is sent as its position, so add new types at the end.
- A request is never sent twice and a redirect is never followed: the application may have changed something. The `Host` is the one that is given. Do not replace the own client with that of Java, which may repeat a `GET`.
- Flow control: the door sends at most 1 MB of an answer before it needs a `CREDIT`, so a slow reader holds up only its own request. It holds at most 24 MB of request bodies at once.
- Whatever the application answers ends at most its request. A frame that cannot be read ends the door.
- An answer that says nothing for 60 seconds ends.

## Dependencies

- Uses: nothing
- Used by: `deploy` (image `asf/egress-proxy`), `asf-execution-adapter-process` (`Frames`)

## Tests

`./mvnw test -pl asf-execution/asf-execution-egress-proxy -am` (`EgressProxyTest`, against a local echo server; `NetworkCheckTest`; `DoorTest`, against a local application).
