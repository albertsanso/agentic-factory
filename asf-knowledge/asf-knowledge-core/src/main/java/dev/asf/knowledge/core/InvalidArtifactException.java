package dev.asf.knowledge.core;

/** The type of an artifact is not published, or its content breaks the schema of the type. */
public class InvalidArtifactException extends RuntimeException {

    public InvalidArtifactException(String message) {
        super(message);
    }
}
