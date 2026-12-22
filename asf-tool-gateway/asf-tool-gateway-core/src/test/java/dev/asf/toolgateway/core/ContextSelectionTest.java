package dev.asf.toolgateway.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class ContextSelectionTest {

    private static final List<String> FILES = List.of(
            "AGENTS.md",
            "README.md",
            "pom.xml",
            "billing/AGENTS.md",
            "billing/pom.xml",
            "billing/src/main/java/Invoice.java",
            "search/AGENTS.md",
            "search/src/main/java/Query.java",
            "search/index/AGENTS.md",
            "search/index/Index.java",
            "docs/adr/0002-queue.md",
            "docs/adr/0001-database.md",
            "docs/notes.md");

    private static List<String> select(Set<String> changed, String task) {
        return ContextSelection.select(FILES, changed, task).stream()
                .map(candidate -> candidate.rank() + " " + candidate.path())
                .toList();
    }

    @Test
    void holdsTheStandardsOfTheRootAndTheDecisionRecordsOfARunWithoutAHint() {
        assertEquals(
                List.of("1 AGENTS.md", "4 docs/adr/0001-database.md", "4 docs/adr/0002-queue.md"),
                select(Set.of(), "Make it faster."));
    }

    @Test
    void holdsTheStandardsOfTheModuleThatTheChangeTouchesAndNoOther() {
        assertEquals(
                List.of("1 AGENTS.md", "2 billing/AGENTS.md"),
                select(Set.of("billing/src/main/java/Invoice.java"), "Review the change.").subList(0, 2));
        assertEquals(4, select(Set.of("billing/src/main/java/Invoice.java"), "Review.").size());
    }

    @Test
    void countsAFileThatTheChangeAdds() {
        assertTrue(select(Set.of("search/src/New.java"), "Review.").contains("2 search/AGENTS.md"));
    }

    @Test
    void holdsTheStandardsOfWhatTheTaskNames() {
        for (var task : List.of(
                "Fix billing/src/main/java/Invoice.java.",
                "Invoice.java rounds wrongly",
                "The billing is wrong",
                "See (billing).")) {
            assertEquals("2 billing/AGENTS.md", select(Set.of(), task).get(1), task);
        }
        for (var task : List.of("Fix NotInvoice.java", "Change Invoice.javax", "The rebilling job")) {
            assertEquals(3, select(Set.of(), task).size(), task);
        }
    }

    @Test
    void ordersDirectoriesByTheirPathsThenDepthThenName() {
        // Both of search count for search; one of them also for search/index, which is deeper than billing.
        var selected = select(
                Set.of("search/index/Index.java", "search/src/main/java/Query.java", "billing/pom.xml"), "Review.");

        assertEquals(
                List.of("2 search/AGENTS.md", "2 search/index/AGENTS.md", "2 billing/AGENTS.md"),
                selected.subList(1, 4));
    }

    @Test
    void takesClaudeMdWhereThereIsNoAgentsMd() {
        var files = List.of("CLAUDE.md", "a/AGENTS.md", "a/CLAUDE.md", "b/CLAUDE.md", "a/x.txt", "b/y.txt");

        var selected = ContextSelection.select(files, Set.of("a/x.txt", "b/y.txt"), "").stream()
                .map(ContextSelection.Candidate::path)
                .toList();

        assertEquals(List.of("CLAUDE.md", "a/AGENTS.md", "b/CLAUDE.md"), selected);
    }

    @Test
    void ignoresAFileNameThatTooManyFilesShare() {
        var files = new ArrayList<String>(List.of("m0/AGENTS.md"));
        IntStream.range(0, 10).forEach(i -> files.add("m" + i + "/index.ts"));
        assertEquals(1, ContextSelection.select(files, Set.of(), "Edit index.ts").size());

        files.add("m10/index.ts");

        assertEquals(List.of(), ContextSelection.select(files, Set.of(), "Edit index.ts"));
    }

    @Test
    void findsNothingInARepositoryWithoutSuchFiles() {
        assertEquals(List.of(), ContextSelection.select(List.of("src/a.c"), Set.of("src/a.c"), "Edit a.c"));
    }

    @Test
    void givesTheSameOrderForTheSameInputInAnyOrderOfTheFiles() {
        var reversed = new ArrayList<>(FILES);
        Collections.reverse(reversed);
        var changed = Set.of("search/index/Index.java", "billing/pom.xml");

        assertEquals(
                ContextSelection.select(FILES, changed, "Invoice.java"),
                ContextSelection.select(reversed, changed, "Invoice.java"));
        assertEquals(ContextSelection.map(FILES), ContextSelection.map(reversed));
    }

    @Test
    void mapsTwoLevelsAndEveryDirectoryWithABuildFile() {
        var map = ContextSelection.map(List.of(
                "pom.xml", "a/b/c/d/e.txt", "a/b/c/package.json", "a/f.txt", "g.txt"));

        assertEquals("""
                ./ (5 files) [pom.xml]
                a/ (3 files)
                a/b/ (2 files)
                a/b/c/ (2 files) [package.json]
                """, map);
    }
}
