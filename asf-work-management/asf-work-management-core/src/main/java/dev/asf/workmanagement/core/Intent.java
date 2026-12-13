package dev.asf.workmanagement.core;

import java.time.Instant;
import java.util.UUID;

public record Intent(UUID id, String channel, String requester, String repository, String text, Instant receivedAt) {}
