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

    /** The names of the users, by their token. */
    private static final java.util.Map<String, String> NAMES = new java.util.concurrent.ConcurrentHashMap<>();

    static String nameOf(String token) {
        return NAMES.get(token);
    }

    /** The password with which each of these users signs in to the portal. */
    static String passwordOf(String name) {
        return "the password of " + name;
    }

    void setPassword(String name, String password) {
        run(password + "\n", new String[] {"set-password", name});
    }

    /** The token of the new user, who can also sign in to the portal. */
    String addUser(String name, String role, String... approves) {
        var token = addUserWithoutPassword(name, role, approves);
        setPassword(name, passwordOf(name));
        return token;
    }

    String addUserWithoutPassword(String name, String role, String... approves) {
        var arguments = new ArrayList<>(List.of("add-user", name, role));
        arguments.addAll(List.of(approves));
        var token = run(arguments.toArray(String[]::new));
        NAMES.put(token, name);
        return token;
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
        return run("", arguments);
    }

    private String run(String input, String[] arguments) {
        var command = new ArrayList<>(List.of("sh", SCRIPT.toString()));
        command.addAll(List.of(arguments));
        try {
            var process = new ProcessBuilder(command)
                    .directory(directory.toFile())
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
            try (var in = process.getOutputStream()) {
                in.write(input.getBytes(StandardCharsets.UTF_8));
            }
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
