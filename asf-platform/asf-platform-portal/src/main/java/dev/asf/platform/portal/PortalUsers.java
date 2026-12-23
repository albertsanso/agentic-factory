package dev.asf.platform.portal;

import dev.asf.platform.web.Caller;
import java.util.List;
import java.util.Optional;

/** The users of the API, who may sign in to the portal. The process that serves it implements this. */
public interface PortalUsers {

    /** The user whose API token has this SHA-256 hash; empty if none has it, or no longer. */
    Optional<PortalUser> byTokenHash(byte[] sha256);

    /** The user with this name, who is signed in. */
    Optional<PortalUser> byName(String name);

    /** {@code caller} is the same as for a request with the API token of the user, so it has the same rights. */
    record PortalUser(Caller caller, String role, List<String> approverRoles) {

        public PortalUser {
            approverRoles = List.copyOf(approverRoles);
        }
    }
}
