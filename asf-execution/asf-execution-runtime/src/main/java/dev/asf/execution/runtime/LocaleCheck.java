package dev.asf.execution.runtime;

import java.nio.charset.StandardCharsets;

/**
 * Java encodes process arguments, environment values and file names as the locale says, and replaces what
 * does not fit with "?". A command would then reach the sandbox changed, and could still succeed.
 */
final class LocaleCheck {

    private LocaleCheck() {}

    static void requireUtf8(String encoding) {
        if (!StandardCharsets.UTF_8.name().equalsIgnoreCase(encoding)) {
            throw new IllegalStateException(("The execution process needs a UTF-8 locale, but its encoding is %s. "
                            + "Non-ASCII characters in commands would be changed. Set LANG=C.UTF-8 and start it "
                            + "again; LC_ALL and LC_CTYPE, if set, override LANG.")
                    .formatted(encoding));
        }
    }
}
