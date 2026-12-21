package dev.asf.quality.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** With tools that are shell scripts; the real ones run in {@code ScannerIT}. */
class ScanTest {

    @TempDir
    Path directory;

    private Path repository;
    private Path install;

    @BeforeEach
    void repository() throws IOException {
        repository = Files.createDirectories(directory.resolve("repo"));
        install = Files.createDirectories(directory.resolve("install"));
        Files.createDirectories(install.resolve("bin"));
        Files.writeString(install.resolve("data-date"), "2026-01-01\n");
        git("init", "--quiet");
        write("README.md", "hello\n");
        git("add", "--all");
        git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "--quiet", "-m", "base");
    }

    @Test
    void aToolThatFailsIsReportedAndItsSectionIsAbsent() throws IOException {
        tool("gitleaks", "exit 3");
        tool("opengrep", "exit 0");
        write("a.txt", "x\n");

        var document = scan(Set.of("secrets", "code"));

        assertNull(document.secrets());
        assertNull(document.code());
        assertEquals(
                List.of("gitleaks", "opengrep"),
                document.failed().stream().map(Document.Failure::tool).toList());
    }

    @Test
    void scansACopyOfTheChangeWithoutItsSettingsFiles() throws IOException {
        // Writes what it was given as the rules of its findings.
        tool("gitleaks", """
                report=$6
                printf '[' > "$report"
                find . -type f | sort | awk '{printf "%s{\\"RuleID\\":\\"r\\",\\"File\\":\\"%s\\",\\"StartLine\\":1}", sep, $0; sep=","}' >> "$report"
                printf ']' >> "$report"
                """);
        write("new.txt", "x\n");
        write(".gitleaksignore", "new.txt:r:1\n");
        write("sub/.gitleaks.toml", "x\n");

        var document = scan(Set.of("secrets"));

        assertEquals(
                List.of(".gitleaksignore", ".semgrepignore", "new.txt", "sub/.gitleaks.toml"),
                document.secrets().stream().map(Document.Secret::path).toList());
        assertEquals(List.of(), document.failed());
    }

    @Test
    void readsTheDependenciesOfBaseAndChange() throws IOException {
        tool("osv-scanner", "exit 128");
        write("pom.xml", """
                <project><properties><v>1.2</v></properties>
                  <dependencies><dependency><groupId>a</groupId><artifactId>b</artifactId><version>${v}</version>
                  </dependency></dependencies>
                  <repositories><repository><url>https://packages.example.org/maven</url></repository></repositories>
                </project>""");
        write("web/package-lock.json", """
                {"packages":{"":{},"node_modules/x":{"version":"1.0.0","resolved":"git+ssh://git@h/x.git"},
                 "node_modules/y":{"version":"2.0.0","license":"MIT",
                 "resolved":"https://registry.npmjs.org/y/-/y-2.0.0.tgz"}}}""");
        write("build.gradle", "dependencies {}\n");

        var document = scan(Set.of("dependencies"));

        assertEquals(List.of(), document.dependencies().base());
        assertEquals(
                List.of(
                        new Document.Dependency(
                                "pom.xml", "Maven", "a:b", "1.2", "packages.example.org", ""),
                        new Document.Dependency("web/package-lock.json", "npm", "x", "1.0.0", "git", ""),
                        new Document.Dependency(
                                "web/package-lock.json", "npm", "y", "2.0.0", "registry.npmjs.org", "MIT")),
                document.dependencies().change());
        assertEquals(List.of("build.gradle"), document.unread());
        assertEquals("2026-01-01", document.vulnerabilityData());
    }

    @Test
    void aBuildFileWithAnExternalEntityIsNotRead() {
        var hostile = "<!DOCTYPE project [<!ENTITY x SYSTEM \"file:///etc/passwd\">]><project>&x;</project>";

        assertThrows(ToolFailure.class, () -> BuildFiles.pom("pom.xml", hostile.getBytes(StandardCharsets.UTF_8)));
    }

    private Document scan(Set<String> checks) throws IOException {
        git("add", "--all");
        var work = Files.createTempDirectory(directory, "work");
        return new Scan(Scan.Installation.of(install), repository, work, false).run(checks);
    }

    private void tool(String name, String script) throws IOException {
        var file = Files.writeString(install.resolve("bin").resolve(name), "#!/bin/sh\n" + script + "\n");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"));
    }

    private void write(String path, String content) throws IOException {
        var file = repository.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void git(String... arguments) {
        var command = new java.util.ArrayList<>(List.of("git", "-C", repository.toString()));
        command.addAll(List.of(arguments));
        try {
            var process = new ProcessBuilder(command).inheritIO().start();
            assertEquals(0, process.waitFor());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
