package dev.asf.platform.portal;

import dev.asf.platform.web.Caller;
import java.util.List;
import java.util.Optional;

/** The users of the API, who may sign in to the portal. The process that serves it implements this. */
public interface PortalUsers {

    /**
     * The user with this name and password. Empty for a wrong one, for an unknown name and for a user without a
     * password, and it takes as long for each of them.
     */
    Optional<PortalUser> signIn(String name, String password);

    /** The user whose sessions have this key; empty if none has it, or no longer. */
    Optional<PortalUser> bySessionKey(byte[] key);

    /** Whether this user has a password, without which they cannot sign. */
    boolean canSign(String name);

    /** The user with this name, who is signed in. */
    Optional<PortalUser> byName(String name);

    /**
     * {@code caller} is the same as for a request with the API token of the user, so it has the same rights.
     * {@code sessionKey} is what a session points to: 32 bytes that change with the password and with the API token, so
     * that replacing either ends the sessions.
     */
    record PortalUser(Caller caller, String role, List<String> approverRoles, byte[] sessionKey) {

        public PortalUser {
            approverRoles = List.copyOf(approverRoles);
        }
    }
}
