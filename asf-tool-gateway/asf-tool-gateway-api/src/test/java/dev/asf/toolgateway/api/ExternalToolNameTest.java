package dev.asf.toolgateway.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExternalToolNameTest {

    @Test
    void joinsAndSplitsAName() {
        assertEquals("docs__search", new ExternalToolName("docs", "search").joined());
        assertEquals(new ExternalToolName("docs", "search"), ExternalToolName.parse("docs__search"));
        assertEquals(new ExternalToolName("my-docs2", "get_page"), ExternalToolName.parse("my-docs2__get_page"));
    }

    @Test
    void keepsTwoUnderscoresInTheNameOfTheTool() {
        assertEquals(new ExternalToolName("docs", "get__page"), ExternalToolName.parse("docs__get__page"));
    }

    @Test
    void refusesWhatNoModelOrServerNameAllows() {
        for (var server : new String[] {"", "Docs", "my_docs", "a".repeat(21), "docs "}) {
            assertThrows(IllegalArgumentException.class, () -> new ExternalToolName(server, "search"), server);
        }
        for (var tool : new String[] {"", "a.b", "a b", "a/b"}) {
            assertThrows(IllegalArgumentException.class, () -> new ExternalToolName("docs", tool), tool);
        }
        assertThrows(IllegalArgumentException.class, () -> ExternalToolName.parse("read_file"));
        assertThrows(IllegalArgumentException.class, () -> ExternalToolName.parse("__search"));
    }

    @Test
    void acceptsSixtyFourCharactersAndNoMore() {
        var longest = new ExternalToolName("docs", "a".repeat(58));

        assertEquals(64, longest.joined().length());
        assertThrows(IllegalArgumentException.class, () -> new ExternalToolName("docs", "a".repeat(59)));
    }

    @Test
    void countsNoBuiltInToolAsExternal() {
        ToolCatalogue.ARGUMENTS.keySet().forEach(name -> assertFalse(ExternalToolName.isExternal(name), name));
        assertTrue(ExternalToolName.isExternal("docs__search"));
        assertTrue(ExternalToolName.isExternal("Not a server__x"));
    }
}
