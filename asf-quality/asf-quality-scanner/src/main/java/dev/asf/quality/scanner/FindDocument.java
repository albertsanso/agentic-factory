package dev.asf.quality.scanner;

import java.util.List;

/**
 * What a search of a checkout found. A match is a file, for a dependency with package and version, and never a line of
 * the file; {@code name} and {@code version} are empty if there is none or it cannot be told. {@code more} says that
 * there were more matches than are listed. {@code unread} are build files that could not be read, so that no match does
 * not say that there is none.
 */
record FindDocument(
        String format,
        String vulnerabilityData,
        List<Match> matches,
        boolean more,
        List<String> unread,
        List<Document.Failure> failed) {

    /** The version of this form. */
    static final String FORMAT = "asf-find/1";

    record Match(String path, String name, String version) {}
}
