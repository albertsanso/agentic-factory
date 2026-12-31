package dev.asf.quality.scanner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code asf-scan <check>...}: scans the change of the checkout in the current folder and writes the document to the
 * standard output. {@code asf-scan find <criterion>} searches the whole checkout instead ({@link Find}). Both end with 0
 * also if a tool failed: the document says so. A call that is not understood ends with 2, which is how the control plane
 * tells an image of an earlier release, and a criterion that cannot be read with 3.
 */
public final class ScanMain {

    private ScanMain() {}

    public static void main(String[] arguments) throws IOException {
        var home = System.getenv().getOrDefault("ASF_SCAN_HOME", "/opt/asf");
        var installation = Scan.Installation.of(Path.of(home));
        var repository = Path.of("").toAbsolutePath();
        if (arguments.length == 2 && arguments[0].equals("find")) {
            find(installation, repository, arguments[1]);
            return;
        }
        var checks = new LinkedHashSet<>(List.of(arguments));
        if (checks.isEmpty() || !Scan.CHECKS.containsAll(checks)) {
            System.err.println("usage: asf-scan secrets|code|dependencies... | asf-scan find <criterion>");
            System.exit(2);
        }
        var online = System.getenv("HTTPS_PROXY") != null || System.getenv("https_proxy") != null;
        var work = Files.createTempDirectory("asf-scan-");
        var document = new Scan(installation, repository, work, online).run(checks);
        System.out.println(new JsonMapper().writeValueAsString(document));
    }

    private static void find(Scan.Installation installation, Path repository, String argument) throws IOException {
        Find.Criterion criterion = null;
        try {
            criterion = Find.Criterion.read(argument);
        } catch (IllegalArgumentException e) {
            System.err.println("The criterion cannot be read");
            System.exit(3);
        }
        var work = Files.createTempDirectory("asf-find-");
        var document = new Find(installation, repository, work).run(criterion);
        System.out.println(new JsonMapper().writeValueAsString(document));
    }
}
