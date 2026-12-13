package dev.asf.execution.core.domain.model;

import java.time.Duration;
import java.util.List;

/** Runs in the repository directory. Output beyond {@code maxOutputBytes} is cut out of the middle. */
public record Program(List<String> arguments, String stdin, Duration timeout, int maxOutputBytes) {}
