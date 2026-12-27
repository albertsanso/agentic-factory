# asf-execution

Sandboxes: containers on this machine, or pods of a cluster (`asf.sandbox.platform`), with a checkout of a repository, each with a kernel of its own from gVisor unless a setting says to share the host's. The only process allowed to create containers.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-execution-api](asf-execution-api/AGENTS.md) | Contract of the sandboxes. |
| [asf-execution-core](asf-execution-core/AGENTS.md) | Sandbox use cases and limits, independent of the container tool. |
| [asf-execution-rest-api](asf-execution-rest-api/AGENTS.md) | HTTP side of `SandboxApi`. |
| [asf-execution-client](asf-execution-client/AGENTS.md) | HTTP implementation of `SandboxApi`, used by the control plane and the tool gateway. |
| [asf-execution-egress-proxy](asf-execution-egress-proxy/AGENTS.md) | Proxy beside a sandbox: `CONNECT` only, to listed hosts only, never to private addresses, TLS never opened. |
| [asf-execution-adapter-process](asf-execution-adapter-process/AGENTS.md) | What the adapters of the platforms share: host programs, Git, the records of the proxy, and the tests that each must pass. |
| [asf-execution-adapter-docker](asf-execution-adapter-docker/AGENTS.md) | Implements the port of the containers with the Docker or Podman command line. |
| [asf-execution-adapter-kubernetes](asf-execution-adapter-kubernetes/AGENTS.md) | Implements the port of the containers with pods of a Kubernetes cluster. |
| [asf-execution-runtime](asf-execution-runtime/AGENTS.md) | Spring Boot process, port 8083. |

## How it fits together

The repository is cloned on the host and copied in, so credentials never enter the sandbox. Work leaves only as a patch. A sandbox has no network, unless its repository lists hosts in `egress`: then its only way out is a proxy of its own (`asf-execution-egress-proxy`) that tunnels `CONNECT` to those hosts, never to private addresses, and records every request.

What holds for a container holds for a pod; on a cluster "the host" is the node. Planned but not present yet: build runners.

A sandbox for a preview (`purpose` `PREVIEW`, control plane only) runs one application, and has a *door* beside it (the image of the proxy, as a container on the sandbox's own internal network, or a second container of its pod): the only way to the application. Execution starts the application and passes requests to the door over one `exec -i`; no port is published. It knows nothing about previews themselves.

A sandbox for a scan (`purpose` `SCAN`) runs the image of the scanners instead of that of the repository, and only the control plane can start one. The control plane also reads single files of a sandbox (`readFile`), for coverage reports.
