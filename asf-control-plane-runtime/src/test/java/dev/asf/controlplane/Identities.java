package dev.asf.controlplane;

import dev.asf.platform.security.BearerTokenInterceptor;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.security.TokenIssuer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Keys and users as {@code scripts/identities.sh} creates them, in a directory of a test. */
record Identities(Path directory) {

    private static final Path SCRIPT = Path.of("../scripts/identities.sh").toAbsolutePath().normalize();

    static Identities in(Path directory) {
        var identities = new Identities(directory);
        identities.run("init");
        return identities;
    }

    /** The token of the new user. */
    String addUser(String name, String role, String... approves) {
        var arguments = new ArrayList<>(List.of("add-user", name, role));
        arguments.addAll(List.of(approves));
        return run(arguments.toArray(String[]::new));
    }

    Path keyFile(ServiceName service) {
        return directory.resolve(".asf/keys/" + service.id() + ".key");
    }

    Path publicKeys() {
        return directory.resolve(".asf/public-keys");
    }

    Path users() {
        return directory.resolve(".asf/users.yaml");
    }

    /** Sends the identity of one service to another. */
    BearerTokenInterceptor as(ServiceName caller, ServiceName receiver) {
        var issuer = TokenIssuer.read(caller, keyFile(caller), Clock.systemUTC());
        return new BearerTokenInterceptor(issuer, receiver, Clock.systemUTC());
    }

    /** The settings with which the control plane reads these files. */
    String[] arguments() {
        return new String[] {
            "--asf.service-key-file=" + keyFile(ServiceName.CONTROL_PLANE),
            "--asf.service-public-keys-dir=" + publicKeys(),
            "--asf.users-file=" + users()
        };
    }

    /** {@code arguments}, followed by the settings for these files. */
    String[] and(String... arguments) {
        return Stream.concat(Stream.of(arguments), Stream.of(arguments())).toArray(String[]::new);
    }

    private String run(String... arguments) {
        var command = new ArrayList<>(List.of("sh", SCRIPT.toString()));
        command.addAll(List.of(arguments));
        try {
            var process = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
            var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (process.waitFor() != 0) {
                throw new IllegalStateException(String.join(" ", command) + " failed");
            }
            return output.strip();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
