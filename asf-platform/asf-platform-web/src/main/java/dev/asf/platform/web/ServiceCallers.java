package dev.asf.platform.web;

import dev.asf.platform.security.PemKeys;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenVerifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The other processes of the factory, known by the tokens that they sign. */
public final class ServiceCallers implements TokenAuthenticator {

    private final TokenVerifier tokens;

    private ServiceCallers(TokenVerifier tokens) {
        this.tokens = tokens;
    }

    /**
     * Reads the public key of each service from {@code <service>.pub}. Those of {@code callers}, which the
     * rules name, must be there. Others are read if they are there: such a service is identified, so that it
     * is told that it is not allowed, instead of being unknown.
     */
    public static ServiceCallers read(
            Path publicKeys, ServiceName receiver, Set<ServiceName> callers, Clock clock) {
        var services = EnumSet.copyOf(callers);
        for (var service : ServiceName.values()) {
            if (Files.exists(publicKeys.resolve(service.id() + ".pub"))) {
                services.add(service);
            }
        }
        return new ServiceCallers(new TokenVerifier(PemKeys.publicKeys(publicKeys, services), receiver, clock));
    }

    /** What a rule names to open an operation to this service. */
    public static String authority(ServiceName service) {
        return "SERVICE_" + service.id();
    }

    @Override
    public Caller authenticate(String token) {
        var service = tokens.verify(token);
        return new Caller(service.id(), service.id(), List.of(authority(service)));
    }
}
