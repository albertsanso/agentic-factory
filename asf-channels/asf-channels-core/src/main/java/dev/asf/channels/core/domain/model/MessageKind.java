package dev.asf.channels.core.domain.model;

/** Why a person got a message. A person gets one of each kind about a notice at most. */
public enum MessageKind {
    FIRST,
    REMINDER,
    /** About a gate that waits too long, or that nobody can be reached about. */
    OPERATORS
}
