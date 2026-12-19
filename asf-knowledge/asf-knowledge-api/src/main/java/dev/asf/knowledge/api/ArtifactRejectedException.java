package dev.asf.knowledge.api;

/** The content of an artifact breaks the schema of its type, or its type is not published. */
public class ArtifactRejectedException extends RuntimeException {

    public ArtifactRejectedException(String message) {
        super(message);
    }
}
