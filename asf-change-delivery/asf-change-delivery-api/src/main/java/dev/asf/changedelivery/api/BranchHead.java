package dev.asf.changedelivery.api;

/** {@code delivered} says whether the head is the commit that the factory made of the change that it delivered. */
public record BranchHead(String head, boolean delivered) {}
