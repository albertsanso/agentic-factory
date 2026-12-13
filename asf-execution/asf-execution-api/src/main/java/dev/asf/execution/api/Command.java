package dev.asf.execution.api;

import java.time.Duration;
import java.util.List;

/** Runs in the repository directory. Output beyond {@code maxOutputBytes} is cut out of the middle. */
public record Command(List<String> arguments, String stdin, Duration timeout, int maxOutputBytes) {}
