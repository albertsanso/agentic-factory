package dev.asf.platform.kernel;

import java.nio.charset.CharacterCodingException;
import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Reads which files a patch touches, from the patch that people approve. It understands what
 * {@code git diff --binary --no-renames} writes with the prefixes {@code a/} and {@code b/}, and nothing else:
 * it rather answers that a patch cannot be read than leave something out.
 *
 * <p>The files of a patch may be in any encoding, so it is read as ISO 8859-1, one character for each byte, which is
 * enough for its structure. Only paths are decoded, as UTF-8; the text of the lines stays as read, one character for
 * each byte.
 */
public final class PatchReader {

    private static final String HEADER = "diff --git ";
    private static final Pattern MODE = Pattern.compile("(old mode|new mode|new file mode|deleted file mode) (\\d{6})");
    private static final Pattern INDEX = Pattern.compile("index ([0-9a-f]+)\\.\\.([0-9a-f]+)(?: (\\d{6}))?");
    // DOTALL: a header quotes a line of the file, and a byte of it may look like U+0085, a line end to "." otherwise.
    private static final Pattern HUNK = Pattern.compile("@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@.*", Pattern.DOTALL);
    private static final Pattern BINARY_BLOCK = Pattern.compile("(literal|delta) \\d+");

    /** The blob of an empty file, with SHA-1 and SHA-256. */
    private static final List<String> EMPTY_BLOBS = List.of(
            "e69de29bb2d1d6434b8b29ae775ad8c2e48c5391",
            "473a0f4c3be8a93681a267e3b1e9a7dcda1185436fe141f7749120a303721813");

    private final String[] lines;
    private int next;
    private final Map<String, String> results = new LinkedHashMap<>();

    private PatchReader(String[] lines) {
        this.lines = lines;
    }

    /** The files in the order of the patch, each once, or empty if the patch cannot be read completely. */
    public static Optional<List<ChangedFile>> read(Patch bytes) {
        return parse(bytes).map(Parsed::files);
    }

    /**
     * Whether the two patches leave the file at {@code path} with the same content and mode. The lines of a
     * {@link ChangedFile} cannot say that for a binary file. False if a patch cannot be read or leaves the file out.
     */
    public static boolean sameResult(Patch first, Patch second, String path) {
        var one = parse(first).map(parsed -> parsed.results().get(path));
        var other = parse(second).map(parsed -> parsed.results().get(path));
        if (one.isEmpty() || other.isEmpty()) {
            return false;
        }
        var left = one.get().split(" ", -1);
        var right = other.get().split(" ", -1);
        if (left.length != right.length) {
            return false;
        }
        for (int i = 0; i < left.length; i++) {
            // Git abbreviates the name of a blob to a length that depends on the repository.
            if (!left[i].startsWith(right[i]) && !right[i].startsWith(left[i])) {
                return false;
            }
        }
        return true;
    }

    private record Parsed(List<ChangedFile> files, Map<String, String> results) {}

    private static Optional<Parsed> parse(Patch bytes) {
        var patch = new String(bytes.bytes(), StandardCharsets.ISO_8859_1);
        if (patch.isEmpty()) {
            return Optional.of(new Parsed(List.of(), Map.of()));
        }
        // Git ends its output with a line break: without one, the end is missing.
        if (!patch.endsWith("\n")) {
            return Optional.empty();
        }
        var reader = new PatchReader(patch.substring(0, patch.length() - 1).split("\n", -1));
        try {
            var files = new LinkedHashMap<String, ChangedFile>();
            while (reader.next < reader.lines.length) {
                var file = reader.file();
                files.merge(file.path(), file, PatchReader::combine);
            }
            return Optional.of(new Parsed(List.copyOf(files.values()), reader.results));
        } catch (Unreadable _) {
            return Optional.empty();
        }
    }

    /** A file that changes its type shows as deleted and added. */
    private static ChangedFile combine(ChangedFile first, ChangedFile second) {
        return new ChangedFile(
                first.path(),
                first.deleted() && second.deleted(),
                first.created() && second.created(),
                first.binary() || second.binary(),
                first.ordinary() && second.ordinary(),
                Stream.concat(first.added().stream(), second.added().stream()).toList(),
                Stream.concat(first.removed().stream(), second.removed().stream()).toList());
    }

    private ChangedFile file() {
        var header = take();
        require(header.startsWith(HEADER));
        var path = path(header.substring(HEADER.length()));
        var ordinary = true;
        var added = false;
        var deleted = false;
        var modeChanges = 0;
        var result = new StringBuilder();
        for (var mode = MODE.matcher(peek()); mode.matches(); mode = MODE.matcher(peek())) {
            take();
            added |= mode.group(1).equals("new file mode");
            deleted |= mode.group(1).equals("deleted file mode");
            modeChanges += mode.group(1).endsWith(" mode") && !mode.group(1).contains("file") ? 1 : 0;
            ordinary &= isOrdinary(mode.group(2));
            if (!mode.group(1).startsWith("old") && !mode.group(1).startsWith("deleted")) {
                result.append(mode.group(2)).append(' ');
            }
        }
        var index = INDEX.matcher(peek());
        if (!index.matches()) {
            // Only a change of the mode has no content to name.
            require(modeChanges == 2);
            requireEndOfFile();
            results.merge(path, result.toString().strip(), (first, second) -> first + " " + second);
            return new ChangedFile(path, false, false, false, ordinary, List.of(), List.of());
        }
        take();
        result.append(index.group(2));
        if (index.group(3) != null) {
            result.append(' ').append(index.group(3));
            ordinary &= isOrdinary(index.group(3));
        }
        var binary = false;
        var addedLines = new ArrayList<ChangedFile.Line>();
        var removedLines = new ArrayList<ChangedFile.Line>();
        if (peek().equals("GIT binary patch")) {
            take();
            binary = true;
            // The change and its reverse.
            binaryBlock();
            binaryBlock();
        } else if (peek().startsWith("--- ")) {
            take();
            require(take().startsWith("+++ "));
            do {
                var hunk = HUNK.matcher(take());
                require(hunk.matches());
                var oldNumber = count(hunk.group(1));
                var oldLeft = count(hunk.group(2));
                var newNumber = count(hunk.group(3));
                var newLeft = count(hunk.group(4));
                while (oldLeft > 0 || newLeft > 0) {
                    var line = take();
                    // Git can be set to write an empty context line without its space.
                    var kind = line.isEmpty() ? ' ' : line.charAt(0);
                    switch (kind) {
                        case ' ' -> {
                            oldLeft--;
                            newLeft--;
                            oldNumber++;
                            newNumber++;
                        }
                        case '-' -> {
                            oldLeft--;
                            removedLines.add(new ChangedFile.Line(oldNumber++, line.substring(1)));
                        }
                        case '+' -> {
                            newLeft--;
                            addedLines.add(new ChangedFile.Line(newNumber++, line.substring(1)));
                        }
                        case '\\' -> {}
                        default -> throw new Unreadable();
                    }
                }
                require(oldLeft == 0 && newLeft == 0);
                if (peek().startsWith("\\")) {
                    take();
                }
            } while (peek().startsWith("@@ "));
        } else {
            // Without content, only an empty file can have appeared or gone.
            require(added && isEmptyBlob(index.group(2)) || deleted && isEmptyBlob(index.group(1)));
        }
        requireEndOfFile();
        results.merge(path, result.toString().strip(), (first, second) -> first + " " + second);
        return new ChangedFile(path, deleted, added, binary, ordinary, addedLines, removedLines);
    }

    private void binaryBlock() {
        require(BINARY_BLOCK.matcher(take()).matches());
        require(!take().isEmpty());
        while (!take().isEmpty()) {
            // The encoded content.
        }
    }

    private void requireEndOfFile() {
        require(next == lines.length || lines[next].startsWith(HEADER));
    }

    private static boolean isOrdinary(String mode) {
        return mode.equals("100644") || mode.equals("100755");
    }

    private static boolean isEmptyBlob(String abbreviated) {
        return EMPTY_BLOBS.stream().anyMatch(blob -> blob.startsWith(abbreviated));
    }

    private static int count(String group) {
        if (group == null) {
            return 1;
        }
        require(group.length() < 10);
        return Integer.parseInt(group);
    }

    /**
     * The path of {@code a/x b/x}. Because renames are off, both names are the same, which makes even a path with
     * spaces clear.
     */
    private static String path(String names) {
        String first;
        String second;
        if (names.startsWith("\"")) {
            var end = closingQuote(names, 0);
            require(names.startsWith(" \"", end + 1));
            var start = end + 2;
            require(closingQuote(names, start) == names.length() - 1);
            first = unquote(names.substring(1, end));
            second = unquote(names.substring(start + 1, names.length() - 1));
        } else {
            var length = (names.length() - 5) / 2;
            require(length > 0 && names.length() == 2 * length + 5 && names.charAt(length + 2) == ' ');
            first = utf8(names.substring(0, length + 2));
            second = utf8(names.substring(length + 3));
        }
        require(first.startsWith("a/") && second.startsWith("b/"));
        var path = first.substring(2);
        require(!path.isEmpty() && path.equals(second.substring(2)));
        return path;
    }

    /** A path that Git did not quote. Rules cannot match one that is not UTF-8. */
    private static String utf8(String name) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(name.getBytes(StandardCharsets.ISO_8859_1)))
                    .toString();
        } catch (CharacterCodingException _) {
            throw new Unreadable();
        }
    }

    private static int closingQuote(String text, int opening) {
        for (int i = opening + 1; i < text.length(); i++) {
            if (text.charAt(i) == '\\') {
                i++;
            } else if (text.charAt(i) == '"') {
                return i;
            }
        }
        throw new Unreadable();
    }

    /** Decodes a name as Git quotes it: like in C, with the bytes of other characters as octal numbers. */
    private static String unquote(String quoted) {
        var bytes = new ByteArrayOutputStream();
        for (int i = 0; i < quoted.length(); ) {
            var c = quoted.charAt(i);
            if (c != '\\') {
                // One byte of the patch.
                bytes.write(c);
                i++;
                continue;
            }
            require(i + 1 < quoted.length());
            var escaped = quoted.charAt(i + 1);
            if (escaped >= '0' && escaped <= '3') {
                require(i + 3 < quoted.length() && octal(quoted.charAt(i + 2)) && octal(quoted.charAt(i + 3)));
                bytes.write(Integer.parseInt(quoted.substring(i + 1, i + 4), 8));
                i += 4;
                continue;
            }
            bytes.write(switch (escaped) {
                case 'a' -> 7;
                case 'b' -> '\b';
                case 't' -> '\t';
                case 'n' -> '\n';
                case 'v' -> 11;
                case 'f' -> '\f';
                case 'r' -> '\r';
                case '"' -> '"';
                case '\\' -> '\\';
                default -> throw new Unreadable();
            });
            i += 2;
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    private static boolean octal(char c) {
        return c >= '0' && c <= '7';
    }

    private String peek() {
        return next < lines.length ? lines[next] : "";
    }

    private String take() {
        require(next < lines.length);
        return lines[next++];
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new Unreadable();
        }
    }

    private static final class Unreadable extends RuntimeException {}
}
