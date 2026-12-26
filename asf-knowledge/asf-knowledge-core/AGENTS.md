# asf-knowledge-core

The `Artifact` aggregate, the schema check and the use cases of the store.

## Contents

- `Artifact`: aggregate root; one output as one version of its work item, stage and type; never changes; in `domain.model`
- `ArtifactType`: a published version with its schema and content hash; in `domain.model`
- `ArtifactStoredEvent`: recorded by `Artifact`; in `domain.event`
- `ArtifactRepository`, `ArtifactContent`, `ArtifactTypeRepository`: outbound ports; in `domain.port`. `ArtifactRepository.add` writes the row, the content and the events in one transaction
- `ArtifactSchemas`: validates JSON against a JSON Schema (draft 2020-12) with `com.networknt:json-schema-validator`, and tells whether a schema describes attributes (`x-content-media-type`) rather than content
- `StoreArtifactCommand`, `PublishArtifactTypesCommand`, `FindArtifactQuery`, `FindLatestArtifactQuery`, `FindStageArtifactsQuery`, `FindArtifactVersionsQuery`, `FindRunArtifactsQuery`, `FindWorkItemRecordsQuery`, `FindArtifactTypeQuery`: the way in, each with its handler in its own `application.<use case>` package
- `ArtifactDetails`: what readers get of an artifact, in place of the aggregate
- `StoredArtifact`: an artifact with its content; `DeclaredArtifactType`: a type as its file declares it
- `InvalidArtifactException`, `InvalidArtifactTypeException`

## Rules

- `StoreArtifactCommandHandler` always validates: it throws `InvalidArtifactException` and stores nothing if the type version is not published or the content breaks its schema. For a type with `x-content-media-type` the attributes, as a JSON object of strings, are checked instead, and the content may be any bytes. Never trust that the producer checked.
- The next version is the highest plus one; a writer that loses the race for it tries again. The same artifact id stores once.
- Content is keyed by its SHA-256: equal bytes are kept once.
- A published type version never changes: declaring it with other content throws, and a declared schema that is not a JSON Schema throws naming its file. Nothing is published then.
- A new handler must be registered in `BusConfiguration` (`asf-control-plane-runtime`).

## Dependencies

- Uses: `asf-platform-kernel`, `commons-core`, `json-schema-validator`
- Used by: `asf-knowledge-persistence`, `asf-knowledge-adapter-api`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-knowledge/asf-knowledge-core -am` (`StoreArtifactCommandHandlerTest`, `PublishArtifactTypesCommandHandlerTest`, with the ports in memory).
