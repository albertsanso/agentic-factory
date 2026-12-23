package dev.asf.governance.core;

/** A refused activation, with what to tell the person. */
public record PolicyRefusal(PolicyRejection rejection, String message) {}
