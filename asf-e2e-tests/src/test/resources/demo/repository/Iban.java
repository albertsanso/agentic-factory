public final class Iban {

    private Iban() {}

    /** Whether the text is a valid IBAN. Spaces between groups are allowed. */
    public static boolean isValid(String text) {
        if (text == null) {
            return false;
        }
        var iban = text.replace(" ", "");
        // TODO: verify the check digits (ISO 13616, mod 97). Only the format is checked so far.
        return iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}");
    }
}
