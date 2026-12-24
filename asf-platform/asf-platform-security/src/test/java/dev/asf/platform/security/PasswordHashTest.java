package dev.asf.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class PasswordHashTest {

    /** Computed with the hashlib of Python for "correct horse". */
    private static final String STORED = "pbkdf2-sha256:600000:00112233445566778899aabbccddeeff:c86dc9e58e15a00450c9f7d3310c51a16b77142b24de7ac79c735ea118c5cf50";

    @Test
    void matchesOnlyItsPassword() {
        var hash = PasswordHash.parse(STORED);

        assertThat(hash.matches("correct horse")).isTrue();
        assertThat(hash.matches("correct horse ")).isFalse();
        assertThat(hash.matches("Correct horse")).isFalse();
        assertThat(hash.matches("")).isFalse();
        assertThat(PasswordHash.OF_NOBODY.matches("correct horse")).isFalse();
    }

    @Test
    void refusesWhatIsNoHashOrTooWeakAndRepeatsNothingOfIt() {
        for (var stored : new String[] {
            "",
            "correct horse",
            STORED.toUpperCase(java.util.Locale.ROOT),
            STORED.substring(1),
            STORED + "0",
            STORED.replace(":600000:", ":99999:"),
            STORED.replace(":600000:", ":9999999:"),
            STORED.replace("sha256", "md5")
        }) {
            assertThatThrownBy(() -> PasswordHash.parse(stored))
                    .isInstanceOf(IllegalArgumentException.class)
                    .satisfies(e -> assertThat(e.getMessage()).doesNotContain("correct", "600000"));
        }
        assertThat(PasswordHash.parse(STORED).toString()).isEqualTo("PasswordHash");
    }
}
