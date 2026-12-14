package dev.asf.platform.kernel;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkflowRefTest {

    @Test
    void readsAsNameAtVersion() {
        assertEquals("simple@1.0.0", new WorkflowRef("simple", "1.0.0").toString());
    }

    @Test
    void needsANameAndAVersion() {
        for (var empty : new String[] {null, "", " "}) {
            assertThrows(IllegalArgumentException.class, () -> new WorkflowRef(empty, "1.0.0"));
            assertThrows(IllegalArgumentException.class, () -> new WorkflowRef("simple", empty));
        }
    }
}
