package dev.asf.execution.api;

import java.time.Duration;
import java.util.List;

/**
 * How to start an application: {@code command} runs in the repository directory and through no shell, and it is ready
 * once a request for the path {@code ready} is answered with a status below 400 within {@code timeout}.
 */
public record ApplicationStart(List<String> command, String ready, Duration timeout) {}
