package dev.asf.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.architecture.Modules.Role;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ModulesTest {

    @Test
    void aModuleWithoutCompiledClassesFailsWithItsName(@TempDir Path root) throws IOException {
        pom(root, "parent", "<modules><module>asf-forgotten-core</module></modules>");
        var module = Files.createDirectories(root.resolve("asf-forgotten-core/src/main/java")).getParent()
                .getParent().getParent();
        pom(module, "asf-forgotten-core", "");

        var failure = assertThrows(IllegalStateException.class, () -> Modules.under(root));

        assertTrue(failure.getMessage().contains("asf-forgotten-core"), failure.getMessage());
    }

    @Test
    void readsNestedModulesAndTheRuntimes() {
        var modules = Modules.under(Path.of(".."));
        var names = modules.all().stream().map(Modules.Module::name).toList();

        assertTrue(names.contains("asf-governance-core"), names.toString());
        assertTrue(names.contains("asf-control-plane-runtime"), names.toString());
        assertTrue(modules.classesOf(Role.OTHER).stream()
                .anyMatch(type -> type.getName().equals("dev.asf.controlplane.BusConfiguration")));
    }

    @Test
    void takesTheRoleFromTheName() {
        assertEquals(Role.REST_API, Role.of("asf-governance-rest-api"));
        assertEquals(Role.ADAPTER_API, Role.of("asf-knowledge-adapter-api"));
        assertEquals(Role.OTHER, Role.of("asf-governance-api"));
        assertEquals(Role.OTHER, Role.of("asf-execution-adapter-docker"));
    }

    private static void pom(Path directory, String artifact, String body) throws IOException {
        Files.writeString(
                directory.resolve("pom.xml"),
                "<project><artifactId>" + artifact + "</artifactId>" + body + "</project>");
    }
}
