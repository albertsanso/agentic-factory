public class HiddenTest {

    public static void main(String[] args) {
        verify(java.util.List.of("*.log"),
                java.util.List.of("a.log", "x/y/a.log"),
                java.util.List.of("a.log.txt", "log"));
        verify(java.util.List.of("/build"),
                java.util.List.of("build", "build/a.txt"),
                java.util.List.of("x/build"));
        verify(java.util.List.of("build/"),
                java.util.List.of("build/a", "x/build/a"),
                java.util.List.of("build", "x/build"));
        verify(java.util.List.of("doc/*.txt"),
                java.util.List.of("doc/a.txt"),
                java.util.List.of("x/doc/a.txt", "doc/x/a.txt"));
        verify(java.util.List.of("**/temp"),
                java.util.List.of("temp", "a/b/temp", "a/temp/f"),
                java.util.List.of("temporary"));
        verify(java.util.List.of("a/**/b"),
                java.util.List.of("a/b", "a/x/b", "a/x/y/b"),
                java.util.List.of("x/a/b", "ab"));
        verify(java.util.List.of("logs/**"),
                java.util.List.of("logs/a", "logs/x/y"),
                java.util.List.of("logs", "x/logs/a"));
        verify(java.util.List.of("*.log", "!keep.log"),
                java.util.List.of("a.log"),
                java.util.List.of("keep.log", "x/keep.log"));
        verify(java.util.List.of("!keep.log", "*.log"),
                java.util.List.of("keep.log"),
                java.util.List.of());
        verify(java.util.List.of("out/", "!out/keep.txt"),
                java.util.List.of("out/keep.txt", "out/a"),
                java.util.List.of());
        verify(java.util.List.of("out/*", "!out/keep.txt"),
                java.util.List.of("out/a", "out/d/keep.txt"),
                java.util.List.of("out/keep.txt"));
        verify(java.util.List.of("/*", "!/src", "/src/*", "!/src/main"),
                java.util.List.of("README", "src/test/A"),
                java.util.List.of("src/main/A"));
        verify(java.util.List.of("file?.txt"),
                java.util.List.of("file1.txt"),
                java.util.List.of("file.txt", "file10.txt", "file/.txt"));
        verify(java.util.List.of("[a-c].o"),
                java.util.List.of("a.o", "x/b.o"),
                java.util.List.of("d.o", "ab.o"));
        verify(java.util.List.of("[!a-c].o"),
                java.util.List.of("d.o"),
                java.util.List.of("a.o"));
        verify(java.util.List.of("\\#notes"),
                java.util.List.of("#notes"),
                java.util.List.of("notes"));
        verify(java.util.List.of("\\!important"),
                java.util.List.of("!important"),
                java.util.List.of("important"));
        verify(java.util.List.of("# comment", "", "trail   "),
                java.util.List.of("trail"),
                java.util.List.of("# comment", "comment"));
        verify(java.util.List.of("space\\ "),
                java.util.List.of("space "),
                java.util.List.of("space"));
        verify(java.util.List.of("a*b"),
                java.util.List.of("ab", "axxb"),
                java.util.List.of("a/b", "ax/yb"));
        verify(java.util.List.of("x**y"),
                java.util.List.of("xy", "xzzy"),
                java.util.List.of("x/y"));
        verify(java.util.List.of("foo"),
                java.util.List.of("foo", "foo/bar", "a/foo/bar"),
                java.util.List.of("afoo", "foob"));
        verify(java.util.List.of("foo/bar"),
                java.util.List.of("foo/bar", "foo/bar/baz"),
                java.util.List.of("x/foo/bar"));
        verify(java.util.List.of("!a"),
                java.util.List.of(),
                java.util.List.of("a"));
    }

    private static void verify(java.util.List<String> lines, java.util.List<String> ignored, java.util.List<String> kept) {
        for (var path : ignored) {
            if (!Ignore.ignored(lines, path)) {
                throw new AssertionError(lines + " keeps " + path);
            }
        }
        for (var path : kept) {
            if (Ignore.ignored(lines, path)) {
                throw new AssertionError(lines + " ignores " + path);
            }
        }
    }
}
