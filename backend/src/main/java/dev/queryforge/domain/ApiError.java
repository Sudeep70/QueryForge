package dev.queryforge.domain;

import java.time.Instant;

public record ApiError(String message, String code, Instant timestamp) { }
