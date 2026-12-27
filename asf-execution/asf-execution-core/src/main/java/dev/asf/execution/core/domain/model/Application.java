package dev.asf.execution.core.domain.model;

import java.time.Duration;

/** The application of a sandbox: the port that it listens on, and how long the sandbox lives. */
public record Application(int port, Duration lifetime) {}
