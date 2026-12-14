package dev.asf.platform.web;

import java.security.Principal;
import java.util.List;

/**
 * Who sends a request, and what they may do. {@code name} is what controllers see as the principal;
 * {@code description} names the caller in logs.
 */
public record Caller(String name, String description, List<String> authorities) implements Principal {

    @Override
    public String getName() {
        return name;
    }

    @Override
    public String toString() {
        return description;
    }
}
