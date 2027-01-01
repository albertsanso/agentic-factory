package dev.asf.issuetracking.core.domain.model;

/**
 * A configured repository whose issues can start work. {@code name} is its name in the factory, {@code tracker} its
 * name in the tracker, and {@code maxOpen} how much work of its issues may be open at a time.
 */
public record TrackedRepository(String name, String tracker, String label, int maxOpen) {}
