package dev.asf.platform.security;

import java.net.InetAddress;
import java.util.Optional;
import org.apache.commons.logging.LogFactory;

/** Tokens can be read on an unencrypted network, so a process says when it can be reached over one. */
public final class Exposure {

    private Exposure() {}

    /** Logs the warning, if there is one. The process starts anyway: a proxy may end TLS in front of it. */
    public static void check(InetAddress address, boolean tls) {
        warning(address, tls).ifPresent(LogFactory.getLog(Exposure.class)::warn);
    }

    /** {@code address} is null when the process listens on every address. */
    static Optional<String> warning(InetAddress address, boolean tls) {
        if (tls || (address != null && address.isLoopbackAddress())) {
            return Optional.empty();
        }
        var listensOn = address == null ? "every address" : address.getHostAddress();
        return Optional.of(("Listening on %s without TLS: whoever can read the network can read the tokens. Configure "
                + "server.ssl, or put a proxy in front that ends TLS.").formatted(listensOn));
    }
}
