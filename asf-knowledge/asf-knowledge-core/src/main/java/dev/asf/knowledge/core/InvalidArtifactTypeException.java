package dev.asf.knowledge.core;

/** A declared type is not a JSON Schema, or a published version of it holds other content. */
public class InvalidArtifactTypeException extends RuntimeException {

    public InvalidArtifactTypeException(String message) {
        super(message);
    }

    public InvalidArtifactTypeException(String message, Throwable cause) {
        super(message, cause);
    }
}
