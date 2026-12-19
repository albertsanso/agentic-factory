package dev.asf.llmgateway.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Every secret in these tests is invented and assembled here, so that no scanner reports this repository. */
class RedactionRulesTest {

    private static final RedactionRules SECRETS = new RedactionRules(Set.of());
    private static final RedactionRules ALL = new RedactionRules(RedactionRules.PERSONAL_KINDS);

    private static final String AWS = "AKIA" + "IOSFODNN7EXAMPLQ";
    private static final String GITHUB = "ghp_" + "Ab3dEf6hIj9lMn2pQr5tUv8xYz1BcD4fGh7J";
    private static final String GITHUB_PAT = "github_pat_" + "11ABCDEFG0abcdefghij_klmnopqrstuvwxyz0123456789ABCDEFGHIJ";
    private static final String GITLAB = "glpat-" + "Ab3dEf6hIj9lMn2pQr5t";
    private static final String SLACK = "xoxb-" + "1234567890-abcdefghijkl";
    private static final String GOOGLE = "AIza" + "SyA1b2C3d4E5f6G7h8I9j0K1l2M3n4O5p6Q";
    private static final String ANTHROPIC = "sk-ant-" + "api03-Ab3dEf6hIj9lMn2pQr5tUv8x";
    private static final String OPENAI = "sk-" + "Ab3dEf6hIj9lMn2pQr5tUv8xYz1BcD4fGh7J";
    private static final String ASF = "asf_" + "0123456789abcdef".repeat(4);
    private static final String JWT = b64("{\"alg\":\"HS256\",\"typ\":\"JWT\"}") + "." + b64("{\"sub\":\"someone\"}") + "."
            + "c2lnbmF0dXJlLWludmVudGVk";
    private static final String KEY = "-----BEGIN " + "PRIVATE KEY-----\nMIIBVQIBADANBgkqhkiG9w0BAQEFAASCAT8wggE7\n"
            + "-----END " + "PRIVATE KEY-----";

    private static String b64(String text) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes());
    }

    private static List<String> kinds(RedactionRules rules, String text) {
        return rules.find(text).stream().map(RedactionRules.Match::kind).toList();
    }

    private static List<String> values(RedactionRules rules, String text) {
        return rules.find(text).stream().map(m -> text.substring(m.start(), m.end())).toList();
    }

    @Test
    void findsTheKnownFormats() {
        var expected = new String[][] {
            {"aws-access-key", AWS},
            {"github-token", GITHUB},
            {"github-token", GITHUB_PAT},
            {"gitlab-token", GITLAB},
            {"slack-token", SLACK},
            {"google-api-key", GOOGLE},
            {"anthropic-api-key", ANTHROPIC},
            {"openai-api-key", OPENAI},
            {"asf-token", ASF},
            {"jwt", JWT},
            {"private-key", KEY},
        };
        for (var e : expected) {
            var text = "before " + e[1] + " after";
            assertEquals(List.of(e[0]), kinds(SECRETS, text), e[0]);
            assertEquals(List.of(e[1]), values(SECRETS, text), e[0]);
        }
    }

    @Test
    void findsAPrivateKeyWithoutItsEnd() {
        var text = "x\n-----BEGIN RSA " + "PRIVATE KEY-----\nMIIBVQIBADANBgkqhkiG9w0B\nmore";

        assertEquals(List.of("private-key"), kinds(SECRETS, text));
        assertTrue(values(SECRETS, text).getFirst().endsWith("more"));
    }

    @Test
    void replacesOnlyThePasswordOfAUrl() {
        var text = "jdbc:postgresql://db:5432/x and postgres://app:s3cretPass@db.example/x";

        assertEquals(List.of("url-password"), kinds(SECRETS, text));
        assertEquals(List.of("s3cretPass"), values(SECRETS, text));
    }

    @Test
    void replacesOnlyTheValueOfACredential() {
        assertEquals(List.of("hunter2hunter2"), values(SECRETS, "DB_PASSWORD=hunter2hunter2\n"));
        assertEquals(List.of("correcthorsebattery"), values(SECRETS, "secret: \"correcthorsebattery\""));
        assertEquals(List.of("abc123def456"), values(SECRETS, "api_key => 'abc123def456'"));
        assertEquals(List.of("Zq8Zq8Zq8Zq8"), values(SECRETS, "{\"token\": \"Zq8Zq8Zq8Zq8\"}"));
    }

    @Test
    void aCredentialNameWinsNothingOverTheFormatOfItsValue() {
        assertEquals(List.of("aws-access-key"), kinds(SECRETS, "aws_secret = \"" + AWS + "\""));
    }

    @Test
    void leavesValuesThatOnlyLookRandom() {
        var hash = "9fceb02d0ae598e95dc970b74767f19372d61af8";
        var lock = "sha512-" + "Zm9vYmFyYmF6cXV4".repeat(8) + "==";
        var text = String.join(
                "\n",
                "commit " + hash,
                "id " + UUID.nameUUIDFromBytes(new byte[] {1}),
                "integrity " + lock,
                "password: ${DB_PASSWORD}",
                "password = os.environ[\"DB_PASSWORD\"]",
                "token: $TOKEN_FROM_CI",
                "secret = System.getenv(\"SECRET\")",
                "password: [redacted:credential:3f9a1c07-1]",
                "token = parseToken(header)",
                "tokenizer: whitespacetokenizer",
                "password: ********",
                "http://localhost:8080/x",
                "https://user:${PASSWORD}@host/x",
                "eyJ-not-a-jwt.nothing.here",
                "ghp_tooshort",
                "AKIA-not-a-key");

        assertEquals(List.of(), kinds(ALL, text));
    }

    @Test
    void personalDataOnlyWhenSwitchedOn() {
        var text = "mail jane.doe@example.org iban GB82 WEST 1234 5698 7654 32 card 4111 1111 1111 1111";

        assertEquals(List.of(), kinds(SECRETS, text));
        assertEquals(List.of("email", "iban", "payment-card"), kinds(ALL, text));
        assertEquals(List.of("email"), kinds(new RedactionRules(Set.of("email")), text));
        assertEquals(List.of("iban"), kinds(new RedactionRules(Set.of("iban")), text));
        assertEquals(List.of("payment-card"), kinds(new RedactionRules(Set.of("payment-card")), text));
        assertEquals(
                List.of("GB82 WEST 1234 5698 7654 32"), values(new RedactionRules(Set.of("iban")), text));
        assertEquals(
                List.of("4111 1111 1111 1111"), values(new RedactionRules(Set.of("payment-card")), text));
    }

    @Test
    void wrongCheckDigitsDoNotMatch() {
        assertEquals(List.of(), kinds(ALL, "GB82 WEST 1234 5698 7654 33"));
        assertEquals(List.of(), kinds(ALL, "4111 1111 1111 1112"));
        assertEquals(List.of("iban"), kinds(ALL, "DE89370400440532013000"));
        assertEquals(List.of("payment-card"), kinds(ALL, "5500-0000-0000-0004"));
    }

    @Test
    void personalDataIsNotInOrdinaryText() {
        assertEquals(List.of(), kinds(ALL, "@Override\nfoo @bar baz 1700000000000 version 1.2.3 a@b"));
    }

    @Test
    void anUnknownKindIsRefusedByName() {
        var e = assertThrows(IllegalArgumentException.class, () -> new RedactionRules(Set.of("email", "passport")));

        assertTrue(e.getMessage().contains("passport"), e.getMessage());
    }

    @Test
    void noRuleTakesAMomentOnHostileText() {
        var size = 60 * 1024;
        var hostile = new String[] {
            "a".repeat(size),
            "0".repeat(size),
            "9 ".repeat(size / 2),
            "-".repeat(size),
            "a@".repeat(size / 2),
            "a.".repeat(size / 2),
            "password=".repeat(size / 9),
            "password:\"".repeat(size / 10),
            "://:@".repeat(size / 5),
            "http://" + "a".repeat(size),
            "-----BEGIN PRIVATE KEY-----".repeat(size / 27),
            "-----BEGIN " + "A ".repeat(size / 2),
            "-----BEGIN PRIVATE KEY-----" + "A".repeat(size),
            "eyJ" + "a".repeat(size),
            "eyJaaaaaa." + "a".repeat(size),
            "eyJaaaaaa.aaaaaa." + "a.".repeat(size / 2),
            "ghp_" + "a".repeat(size),
            "AKIA" + "A".repeat(size),
            "sk-" + "a".repeat(size),
            "sk-ant-" + "a-".repeat(size / 2),
            "xoxb-" + "1-".repeat(size / 2),
            "DE89" + " 3704".repeat(size / 5),
            "DE89" + "3704".repeat(size / 4),
            "4" + "1 ".repeat(size / 2),
            "4" + "1-".repeat(size / 2),
            "1".repeat(size) + "x",
        };
        for (var text : hostile) {
            var started = System.nanoTime();
            ALL.find(text);
            var took = Duration.ofNanos(System.nanoTime() - started);
            assertTrue(took.compareTo(Duration.ofSeconds(1)) < 0, took + " for " + text.substring(0, 20));
        }
    }
}
