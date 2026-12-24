package dev.asf.workmanagement.core.domain.model;

/**
 * A version of a requirement in the scope of an iteration. {@code chosenBy} is the person who put it there, or null for
 * the factory. {@code carriedOver} says that the iteration before did not finish it.
 */
public record Commitment(int requirement, int version, String chosenBy, boolean carriedOver) {}
