package dev.asf.governance.api;

/** Why the factory does not merge a change without a person: a code that programs know, and the reason in words. */
public record MergeReason(String code, String detail) {}
