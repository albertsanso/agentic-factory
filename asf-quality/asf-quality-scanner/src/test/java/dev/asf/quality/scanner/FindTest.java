package dev.asf.quality.scanner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

/** With an OSV-Scanner that is a shell script; the real one runs in {@code ScannerIT}. */
class FindTest {

    private static final String LINE = "secret-line-of-the-file";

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
    }

    @Test
    void findsATextInTrackedFilesAlone() throws IOException {
        write("a/b.txt", LINE + " needle\n");
        write("c.java", "needle\n");
        commit();
        write("untracked.txt", "needle\n");

        var document = find(new Find.Criterion.Text("needle", List.of()));

        assertEquals(List.of("a/b.txt", "c.java"), paths(document));
        assertEquals("asf-find/1", document.format());
        assertNull(document.vulnerabilityData());
        assertFalse(new JsonMapper().writeValueAsString(document).contains(LINE));
        assertEquals(List.of(), paths(find(new Find.Criterion.Text("absent", List.of()))));
    }

    @Test
    void searchesOnlyTheFilesOfThePathPatterns() throws IOException {
        write("a/b.txt", "needle\n");
        write("c.java", "needle\n");
        commit();

        assertEquals(List.of("c.java"), paths(find(new Find.Criterion.Text("needle", List.of("**/*.java")))));
        assertEquals(List.of(), paths(find(new Find.Criterion.Text("needle", List.of(":(exclude)c.java")))));
    }

    @Test
    void aTextIsNeitherAnOptionNorAPattern() throws IOException {
        write("options.txt", "--open-files-in-pager=id\n");
        write("quotes.txt", "a \"b' $(id) `id` ;\n");
        write("pattern.txt", "a.*[b]\n");
        write("plain.txt", "axxxb\n");
        commit();

        assertEquals(
                List.of("options.txt"),
                paths(find(new Find.Criterion.Text("--open-files-in-pager=id", List.of()))));
        assertEquals(List.of("quotes.txt"), paths(find(new Find.Criterion.Text("\"b' $(id) `id`", List.of()))));
        assertEquals(List.of("pattern.txt"), paths(find(new Find.Criterion.Text("a.*[b]", List.of()))));
    }

    @Test
    void doesNotFollowALinkThatLeadsOutOfTheCheckout() throws IOException {
        var outside = Files.writeString(directory.resolve("outside.xml"), pom("a", "b", "1") + "needle\n");
        Files.createSymbolicLink(repository.resolve("pom.xml"), outside);
        commit();

        assertEquals(List.of(), paths(find(new Find.Criterion.Text("needle", List.of()))));
        var dependency = find(new Find.Criterion.Dependency("Maven", "a:b", ""));
        assertEquals(List.of(), dependency.matches());
        assertEquals(List.of("pom.xml"), dependency.unread());
    }

    @Test
    void listsAtMostFiftyMatchesAndSaysThatThereAreMore() throws IOException {
        for (int i = 0; i < 60; i++) {
            write("f" + i + ".txt", "needle\n");
        }
        commit();

        var document = find(new Find.Criterion.Text("needle", List.of()));

        assertEquals(50, document.matches().size());
        assertTrue(document.more());
    }

    @Test
    void findsADependencyInAnotherVersionThanTheTarget() throws IOException {
        write("pom.xml", pom("a", "b", "1.0"));
        write("new/pom.xml", pom("a", "b", "2.0"));
        write("web/package-lock.json", "{\"packages\":{\"node_modules/x\":{\"version\":\"1.0.0\"}}}");
        commit();

        assertEquals(
                List.of(new FindDocument.Match("pom.xml", "a:b", "1.0")),
                find(new Find.Criterion.Dependency("Maven", "a:b", "2.0")).matches());
        assertEquals(2, find(new Find.Criterion.Dependency("Maven", "a:b", "")).matches().size());
        assertEquals(
                List.of(new FindDocument.Match("web/package-lock.json", "x", "1.0.0")),
                find(new Find.Criterion.Dependency("npm", "x", "")).matches());
        assertEquals(List.of(), find(new Find.Criterion.Dependency("npm", "a:b", "")).matches());
    }

    @Test
    void aVersionFromAParentIsUnknownAndAMatch() throws IOException {
        write("pom.xml", """
                <project><parent><groupId>p</groupId><artifactId>p</artifactId><version>1</version></parent>
                <dependencies><dependency><groupId>a</groupId><artifactId>b</artifactId></dependency></dependencies>
                </project>""");
        commit();

        assertEquals(
                List.of(new FindDocument.Match("pom.xml", "a:b", "")),
                find(new Find.Criterion.Dependency("Maven", "a:b", "2.0")).matches());
    }

    @Test
    void findsAVersionThatIsOnlyManaged() throws IOException {
        write("pom.xml", """
                <project><dependencyManagement><dependencies><dependency><groupId>a</groupId><artifactId>b</artifactId>
                <version>1.0</version></dependency></dependencies></dependencyManagement></project>""");
        commit();

        assertEquals(1, find(new Find.Criterion.Dependency("Maven", "a:b", "2.0")).matches().size());
    }

    @Test
    void namesTheBuildFilesThatItCannotRead() throws IOException {
        write("build.gradle", "dependencies {}\n");
        write("broken/pom.xml", "<project>");
        write("alone/package.json", "{}");
        write("web/package.json", "{}");
        write("web/package-lock.json", "{\"packages\":{}}");
        write("web/sub/package.json", "{}");
        write("old/package-lock.json", "{\"lockfileVersion\":1}");
        commit();

        var document = find(new Find.Criterion.Dependency("Maven", "a:b", ""));

        assertEquals(
                List.of("alone/package.json", "broken/pom.xml", "build.gradle", "old/package-lock.json"),
                document.unread());
    }

    @Test
    void findsAnAdvisoryByItsIdOrAnAlias() throws IOException {
        tool("""
                printf '{"results":[{"source":{"path":"%s/pom.xml"},"packages":[{"package":{"ecosystem":"Maven",\
                "name":"a:b","version":"1.0"},"vulnerabilities":[{"id":"GHSA-aaaa","aliases":["CVE-2021-1"]}]}]}]}' \
                "$PWD" > "${11}"
                exit 1""");
        write("pom.xml", pom("a", "b", "1.0"));
        write("build.gradle", "x\n");
        commit();

        for (var id : List.of("GHSA-aaaa", "cve-2021-1")) {
            var document = find(new Find.Criterion.Advisory(id));
            assertEquals(List.of(new FindDocument.Match("pom.xml", "a:b", "1.0")), document.matches(), id);
            assertEquals("2026-01-01", document.vulnerabilityData());
            assertEquals(List.of("build.gradle"), document.unread());
        }
        assertEquals(List.of(), find(new Find.Criterion.Advisory("CVE-2000-1")).matches());
    }

    @Test
    void aScannerThatFailsIsReported() throws IOException {
        tool("exit 7");
        write("pom.xml", pom("a", "b", "1.0"));
        commit();

        var document = find(new Find.Criterion.Advisory("CVE-2021-1"));

        assertEquals(List.of("osv-scanner"), document.failed().stream().map(Document.Failure::tool).toList());
    }

    @Test
    void readsACriterionStrictly() {
        assertEquals(
                new Find.Criterion.Text("-x", List.of("*.java")),
                Find.Criterion.read("{\"kind\":\"text\",\"text\":\"-x\",\"paths\":[\"*.java\"]}"));
        for (var broken : List.of("", "x", "{}", "{\"kind\":\"text\",\"text\":\"a\\nb\"}", "{\"kind\":\"advisory\"}")) {
            assertThrows(IllegalArgumentException.class, () -> Find.Criterion.read(broken), broken);
        }
    }

    private static String pom(String group, String artifact, String version) {
        return "<project><dependencies><dependency><groupId>%s</groupId><artifactId>%s</artifactId><version>%s</version>"
                .formatted(group, artifact, version) + "</dependency></dependencies></project>";
    }

    private static List<String> paths(FindDocument document) {
        return document.matches().stream().map(FindDocument.Match::path).toList();
    }

    private FindDocument find(Find.Criterion criterion) throws IOException {
        var work = Files.createTempDirectory(directory, "work");
        return new Find(Scan.Installation.of(install), repository, work).run(criterion);
    }

    private void tool(String script) throws IOException {
        var file = Files.writeString(install.resolve("bin/osv-scanner"), "#!/bin/sh\n" + script + "\n");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwx------"));
    }

    private void write(String path, String content) throws IOException {
        var file = repository.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private void commit() {
        git("add", "--all");
        git("-c", "user.name=t", "-c", "user.email=t@t", "commit", "--quiet", "-m", "base");
    }

    private void git(String... arguments) {
        var command = new ArrayList<>(List.of("git", "-C", repository.toString()));
        command.addAll(List.of(arguments));
        try {
            var process = new ProcessBuilder(command).inheritIO().start();
            assertEquals(0, process.waitFor());
        } catch (IOException | InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }
}
