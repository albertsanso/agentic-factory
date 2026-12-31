package dev.asf.quality.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/** On output that the pinned versions of the tools wrote for a planted change. */
class OutputsTest {

    private static final UnaryOperator<String> PATHS = path -> path.replace("/w/", "");

    @Test
    void readsTheSecretsOfGitleaksWithoutTheirValues() throws IOException {
        var secrets = Outputs.gitleaks(recorded("gitleaks.json"), PATHS);

        assertEquals(List.of(new Document.Secret("github-pat", "src/main/java/a/Keys.java", 2)), secrets);
    }

    @Test
    void readsTheFindingsOfOpengrep() throws IOException {
        var found = Outputs.opengrep(recorded("opengrep.json"), "t.rulesel.", PATHS);

        var code = found.findings().getFirst();
        assertEquals("java.lang.security.audit.crypto.use-of-md5", code.rule());
        assertEquals("WARNING", code.severity());
        assertEquals("security", code.category());
        assertEquals(5, code.line());
        assertTrue(code.weakness().startsWith("CWE-328"), code.weakness());
    }

    @Test
    void namesTheFilesThatOpengrepReadInPart() throws IOException {
        var found = Outputs.opengrep(recorded("opengrep-partial.json"), "t.rulesel.", PATHS);

        assertEquals(List.of("New.java", "Broken.java"), found.unparsed());
    }

    @Test
    void readsTheVulnerabilitiesOfOsvScanner() throws IOException {
        var found = Outputs.vulnerabilities(recorded("osv.json"), PATHS);

        assertTrue(found.stream().anyMatch(v -> v.name().equals("org.apache.logging.log4j:log4j-core")
                && v.severity().equals("critical") && v.path().equals("pom.xml")));
        assertTrue(found.stream().anyMatch(v -> v.name().equals("lodash") && v.ecosystem().equals("npm")));
    }

    @Test
    void findsTheRecordedVulnerabilitiesByTheirAdvisory() throws IOException {
        var first = Outputs.vulnerabilities(recorded("osv.json"), PATHS).getFirst();

        var matches = Outputs.advisory(recorded("osv.json"), first.id(), PATHS);

        assertTrue(matches.contains(new FindDocument.Match(first.path(), first.name(), first.version())));
        assertEquals(List.of(), Outputs.advisory(recorded("osv.json"), "CVE-1999-0000", PATHS));
    }

    @Test
    void aBrokenResultIsAFailureAndNeverEmpty() {
        for (var broken : List.of("", "{", "null", "{\"results\": 1}", "[{}]")) {
            var bytes = broken.getBytes(StandardCharsets.UTF_8);
            assertThrows(ToolFailure.class, () -> Outputs.gitleaks(bytes, PATHS), broken);
            assertThrows(ToolFailure.class, () -> Outputs.opengrep(bytes, "", PATHS), broken);
            assertThrows(ToolFailure.class, () -> Outputs.vulnerabilities(bytes, PATHS), broken);
            assertThrows(ToolFailure.class, () -> Outputs.advisory(bytes, "CVE-2021-1", PATHS), broken);
        }
    }

    @Test
    void anErrorOfOpengrepIsAFailure() {
        var output = "{\"results\":[],\"errors\":[{\"level\":\"error\",\"type\":\"Timeout\"}]}";

        assertThrows(
                ToolFailure.class,
                () -> Outputs.opengrep(output.getBytes(StandardCharsets.UTF_8), "", PATHS));
    }

    private static byte[] recorded(String name) throws IOException {
        try (var file = OutputsTest.class.getResourceAsStream("/recorded/" + name)) {
            return file.readAllBytes();
        }
    }
}
