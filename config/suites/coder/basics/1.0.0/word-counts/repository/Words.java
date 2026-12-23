/** Looks at the words of a text. */
final class Words {

    static int count(String text) {
        var trimmed = text.strip();
        return trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
    }
}
