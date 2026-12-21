package dev.asf.quality.scanner;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@code asf-scan <check>...}: scans the change of the checkout in the current folder and writes the document to the
 * standard output. It ends with 0 also if a tool failed: the document says so.
 */
public final class ScanMain {

    private ScanMain() {}

    public static void main(String[] arguments) throws IOException {
        var checks = new LinkedHashSet<>(List.of(arguments));
        if (checks.isEmpty() || !Scan.CHECKS.containsAll(checks)) {
            System.err.println("usage: asf-scan secrets|code|dependencies...");
            System.exit(2);
        }
        var home = System.getenv().getOrDefault("ASF_SCAN_HOME", "/opt/asf");
        var online = System.getenv("HTTPS_PROXY") != null || System.getenv("https_proxy") != null;
        var work = Files.createTempDirectory("asf-scan-");
        var document = new Scan(
                        Scan.Installation.of(Path.of(home)), Path.of("").toAbsolutePath(), work, online)
                .run(checks);
        System.out.println(new JsonMapper().writeValueAsString(document));
    }
}
