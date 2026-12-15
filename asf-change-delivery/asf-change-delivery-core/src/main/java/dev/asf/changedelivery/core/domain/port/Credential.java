package dev.asf.changedelivery.core.domain.port;

/**
 * The right to write to one repository for one delivery. Only the adapter that issued it knows what it holds, and
 * it never appears in a message, a log or a file.
 */
public interface Credential {}
