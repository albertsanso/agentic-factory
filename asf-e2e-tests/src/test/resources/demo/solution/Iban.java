public final class Iban {

    private Iban() {}

    /** Whether the text is a valid IBAN. Spaces between groups are allowed. */
    public static boolean isValid(String text) {
        if (text == null) {
            return false;
        }
        var iban = text.replace(" ", "");
        if (!iban.matches("[A-Z]{2}[0-9]{2}[A-Z0-9]{11,30}")) {
            return false;
        }
        // Country code and check digits move to the end, letters count as 10 to 35.
        var remainder = 0;
        for (var character : (iban.substring(4) + iban.substring(0, 4)).toCharArray()) {
            var value = Character.digit(character, 36);
            remainder = (remainder * (value > 9 ? 100 : 10) + value) % 97;
        }
        return remainder == 1;
    }
}
