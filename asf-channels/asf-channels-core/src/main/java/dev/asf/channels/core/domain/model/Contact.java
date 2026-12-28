package dev.asf.channels.core.domain.model;

/** A user of the factory who has a chat account. */
public record Contact(String user, String account, boolean operator) {}
