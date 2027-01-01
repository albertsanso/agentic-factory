package dev.asf.governance.core;

/** Why a change is not merged without a person: a code that programs know, and the reason in words. */
public record MergeReason(String code, String detail) {}
