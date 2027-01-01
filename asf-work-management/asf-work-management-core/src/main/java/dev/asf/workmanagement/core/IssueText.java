package dev.asf.workmanagement.core;

import java.util.regex.Pattern;

/**
 * Removes from the text of an issue what the issue does not show its readers: HTML comments, and characters that are
 * invisible or change the direction of text. An author could otherwise say more to the agents than to the person who
 * sets the label.
 */
public final class IssueText {

    /** A comment that is not closed hides all that follows it. */
    private static final Pattern COMMENT = Pattern.compile("<!--(?:>|->|.*?(?:--!?>|\\z))", Pattern.DOTALL);

    private IssueText() {}

    public static String clean(String text) {
        if (text == null) {
            return "";
        }
        // Characters first: without them, what was not a comment before can be one.
        var visible = new StringBuilder(text.length());
        text.codePoints().filter(IssueText::isShown).forEach(visible::appendCodePoint);
        return COMMENT.matcher(visible).replaceAll("").strip();
    }

    private static boolean isShown(int character) {
        if (character == '\n' || character == '\t') {
            return true;
        }
        var type = Character.getType(character);
        if (type == Character.CONTROL
                || type == Character.FORMAT
                || type == Character.PRIVATE_USE
                || type == Character.UNASSIGNED
                || type == Character.SURROGATE) {
            return false;
        }
        // Variation selectors, and the letters that are drawn as nothing.
        return !(character >= 0xFE00 && character <= 0xFE0F
                || character >= 0xE0100 && character <= 0xE01EF
                || character == 0x034F
                || character == 0x115F
                || character == 0x1160
                || character == 0x3164
                || character == 0xFFA0);
    }
}
