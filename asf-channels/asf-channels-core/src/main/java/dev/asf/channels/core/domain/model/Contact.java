package dev.asf.channels.core.domain.model;

/** A user of the factory who has a chat account. {@code github} is their login there, or null. */
public record Contact(String user, String account, boolean operator, String github) {

    public Contact(String user, String account, boolean operator) {
        this(user, account, operator, null);
    }
}
