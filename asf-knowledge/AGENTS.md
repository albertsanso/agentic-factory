# asf-knowledge

Bounded context that owns what runs produce: versioned, immutable artifacts (reports and change sets) and the published types, with their JSON Schemas, that artifacts must follow. Runs inside the control plane in phase 1; a runtime of its own and an S3 adapter come in phase 2.

## Submodules

| Submodule | Responsibility |
| --- | --- |
| [asf-knowledge-api](asf-knowledge-api/AGENTS.md) | Contract of the store: `ArtifactStore`, `ArtifactTypes` and the event `ArtifactStored`. |
| [asf-knowledge-core](asf-knowledge-core/AGENTS.md) | The `Artifact` aggregate, the content port, schema validation and the use cases that store, find and publish. |
| [asf-knowledge-persistence](asf-knowledge-persistence/AGENTS.md) | Schema `knowledge`: artifact rows, content by SHA-256, published types. |
| [asf-knowledge-adapter-api](asf-knowledge-adapter-api/AGENTS.md) | Serves `ArtifactStore` and `ArtifactTypes` in process, through the buses. |

## How it fits together

Agent execution stores the report and the change set of each finished run with `ArtifactStore`, and delivery's imported changes become change sets too; governance and change delivery read them back through `StageResults` of agent execution. Each stage that runs again adds a version; nothing is overwritten. The content of an artifact is usually UTF-8 JSON, validated against the schema of its type each time it is stored. A type whose schema has the keyword `x-content-media-type`, such as `change-set@2.0.0` and `task-change-set@1.0.0`, holds raw bytes instead: the schema then validates the attributes, and the content is stored as it is. The control plane publishes the types from `config/artifact-types` at startup, before the agents that name them.

There is no `-client` or `-rest-api` yet: the store is only used inside the control plane.
