package dev.asf.execution.core.domain.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class RepositoryTest {

    @Test
    void rejectsEgressEntriesThatAreNotHostNames() {
        for (var bad : List.of(
                "*.npmjs.org", "https://registry.test", "registry.test/path", "registry.test:0",
                "registry.test:99999", "", "registry.test:x", ":443")) {
            assertThrows(IllegalArgumentException.class, () -> new Repository("u", "i", List.of(bad)), bad);
        }
    }

    @Test
    void acceptsHostsWithAnOptionalPort() {
        var repository = new Repository("u", "i", List.of("Registry.Test", "registry.test:8443", "127.0.0.1"));

        assertEquals(3, repository.egress().size());
    }

    @Test
    void hasNoEgressByDefault() {
        assertEquals(List.of(), new Repository("u", "i").egress());
        assertEquals(List.of(), new Repository("u", "i", null).egress());
    }
}
