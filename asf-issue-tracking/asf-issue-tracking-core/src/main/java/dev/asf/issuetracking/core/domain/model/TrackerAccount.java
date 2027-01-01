package dev.asf.issuetracking.core.domain.model;

/** An account of the tracker. The login can be given up and taken by others; the ID stays with the account. */
public record TrackerAccount(String login, long id) {}
