package dev.asf.llmgateway.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The formats that are detected. Secrets are always on; personal data only when named. The text is untrusted
 * and up to 60 KB per tool result, so every repetition is bounded and every pattern starts at a fixed
 * anchor.
 */
final class RedactionRules {

    /** The kinds of personal data that can be switched on. */
    static final Set<String> PERSONAL_KINDS = Set.of("email", "iban", "payment-card");

    /** A value found in a text: the span of the value only, not of the name it is assigned to. */
    record Match(int start, int end, String kind) {}

    private record Rule(String kind, Pattern pattern, int group, Predicate<String> accepts) {}

    private static final String B64URL = "[A-Za-z0-9_-]";

    private static final List<Rule> SECRETS = List.of(
            rule(
                    "private-key",
                    "-----BEGIN (?:[A-Z0-9]{1,20} ){0,3}PRIVATE KEY-----[\\s\\S]{0,16384}?"
                            + "(?:-----END (?:[A-Z0-9]{1,20} ){0,3}PRIVATE KEY-----|(?=-----BEGIN )|\\z)",
                    0,
                    _ -> true),
            rule("aws-access-key", "\\b(?:AKIA|ASIA|AGPA|AIDA|AROA|ANPA|ANVA|AIPA)[A-Z2-7]{16}\\b", 0, _ -> true),
            rule(
                    "github-token",
                    "\\b(?:gh[pousr]_[A-Za-z0-9]{36,255}|github_pat_[A-Za-z0-9_]{22,255})(?![A-Za-z0-9_])",
                    0,
                    _ -> true),
            rule("gitlab-token", "\\bglpat-[A-Za-z0-9_-]{20,50}(?![A-Za-z0-9_-])", 0, _ -> true),
            rule("slack-token", "\\bxox[abprs]-[A-Za-z0-9-]{10,72}(?![A-Za-z0-9-])", 0, _ -> true),
            rule("google-api-key", "\\bAIza[0-9A-Za-z_-]{35}(?![A-Za-z0-9_-])", 0, _ -> true),
            rule("anthropic-api-key", "\\bsk-ant-[A-Za-z0-9_-]{20,200}(?![A-Za-z0-9_-])", 0, _ -> true),
            rule("openai-api-key", "\\bsk-(?:proj-)?[A-Za-z0-9_-]{32,200}(?![A-Za-z0-9_-])", 0, _ -> true),
            rule("asf-token", "\\basf_[0-9a-f]{64}(?![0-9a-zA-Z])", 0, _ -> true),
            rule(
                    "jwt",
                    "\\beyJ" + B64URL + "{5,2000}\\." + B64URL + "{5,4000}\\." + B64URL + "{0,1000}(?!" + B64URL + ")",
                    0,
                    RedactionRules::isJwt),
            rule(
                    "url-password",
                    "\\b[A-Za-z][A-Za-z0-9+.-]{1,20}://[^\\s:/@]{1,100}:([^\\s@/]{3,200})@",
                    1,
                    value -> !isReference(value)),
            rule(
                    "credential",
                    "(?i)(?:password|passwd|secret|token|api[_-]?key|credential)[A-Za-z0-9_.-]{0,30}[\"']?\\s{0,5}"
                            + "(?::=|=>|[=:])\\s{0,5}([\"']?)([^\\s\"'`,;]{8,200})",
                    2,
                    null));

    private static final List<Rule> PERSONAL = List.of(
            rule(
                    "email",
                    "(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]{1,64}@[A-Za-z0-9-]{1,63}(?:\\.[A-Za-z0-9-]{1,63}){0,5}"
                            + "\\.[A-Za-z]{2,24}(?![A-Za-z0-9-])",
                    0,
                    _ -> true),
            rule(
                    "iban",
                    "(?<![A-Za-z0-9])[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){2,7}(?: ?[A-Z0-9]{1,3})?(?![A-Za-z0-9])",
                    0,
                    RedactionRules::isIban),
            rule(
                    "payment-card",
                    "(?<![0-9])[2-6](?:[ -]?[0-9]){12,18}(?![0-9])",
                    0,
                    RedactionRules::isCard));

    /** Matches the text of a placeholder, whatever its run. */
    static final Pattern PLACEHOLDER = Pattern.compile("\\[redacted:[a-z0-9-]{1,40}:[0-9a-f]{8}-[0-9]{1,9}]");

    private final List<Rule> active = new ArrayList<>();

    /** @throws IllegalArgumentException if a kind of personal data is not known */
    RedactionRules(Set<String> personalKinds) {
        for (var kind : personalKinds) {
            if (!PERSONAL_KINDS.contains(kind)) {
                throw new IllegalArgumentException("Unknown kind of personal data to redact: '" + kind
                        + "'; known are " + new java.util.TreeSet<>(PERSONAL_KINDS));
            }
        }
        active.addAll(SECRETS);
        PERSONAL.stream().filter(rule -> personalKinds.contains(rule.kind())).forEach(active::add);
    }

    /** The values in the text, in order, without overlaps. Where rules overlap, the earlier one wins. */
    List<Match> find(String text) {
        var found = new ArrayList<Match>();
        for (int index = 0; index < active.size(); index++) {
            var rule = active.get(index);
            var matcher = rule.pattern().matcher(text);
            while (matcher.find()) {
                var value = matcher.group(rule.group());
                if (accepts(rule, matcher, value)) {
                    found.add(new Match(matcher.start(rule.group()), matcher.end(rule.group()), rule.kind()));
                }
            }
        }
        // Stable: rules were added by priority, so the first of equal starts is the one to keep.
        found.sort(Comparator.comparingInt(Match::start));
        var kept = new ArrayList<Match>();
        int end = 0;
        for (var match : found) {
            if (match.start() >= end) {
                kept.add(match);
                end = match.end();
            }
        }
        return kept;
    }

    private static boolean accepts(Rule rule, java.util.regex.Matcher matcher, String value) {
        if (rule.accepts() != null) {
            return rule.accepts().test(value);
        }
        // credential: a literal, not a reference to one
        var quoted = !matcher.group(1).isEmpty();
        if (isReference(value)) {
            return false;
        }
        // An unquoted word can be a name in code; a literal has a digit or a symbol, or is quoted.
        return quoted || value.chars().anyMatch(c -> !Character.isLetter(c) && c != '_' && c != '.');
    }

    /** A reference to a value that is somewhere else: a variable, a function call, a template. */
    private static boolean isReference(String value) {
        return value.startsWith("$")
                || value.startsWith("%")
                || value.startsWith("<")
                || value.startsWith("{")
                || value.startsWith("@")
                || value.startsWith("#{")
                || value.contains("${")
                || value.contains("(")
                || value.contains("getenv")
                || value.contains("environ")
                || value.contains("[redacted:")
                || value.startsWith("*")
                || value.chars().allMatch(c -> c == 'x' || c == 'X' || c == '*' || c == '.');
    }

    private static boolean isJwt(String value) {
        try {
            var header = new String(
                    Base64.getUrlDecoder().decode(value.substring(0, value.indexOf('.'))), StandardCharsets.UTF_8);
            return header.startsWith("{") && header.contains("\"");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isIban(String value) {
        var iban = value.replace(" ", "");
        if (iban.length() < 15 || iban.length() > 34) {
            return false;
        }
        var rearranged = iban.substring(4) + iban.substring(0, 4);
        int remainder = 0;
        for (int i = 0; i < rearranged.length(); i++) {
            int digit = Character.digit(rearranged.charAt(i), 36);
            // Letters count as two digits, 10 to 35.
            remainder = digit >= 10 ? (remainder * 100 + digit) % 97 : (remainder * 10 + digit) % 97;
        }
        return remainder == 1;
    }

    private static boolean isCard(String value) {
        int sum = 0;
        int digits = 0;
        for (int i = value.length() - 1; i >= 0; i--) {
            char c = value.charAt(i);
            if (c == ' ' || c == '-') {
                continue;
            }
            int digit = c - '0';
            if (digits % 2 == 1) {
                digit *= 2;
                if (digit > 9) {
                    digit -= 9;
                }
            }
            sum += digit;
            digits++;
        }
        return digits >= 13 && digits <= 19 && sum % 10 == 0;
    }

    private static Rule rule(String kind, String regex, int group, Predicate<String> accepts) {
        return new Rule(kind, Pattern.compile(regex), group, accepts);
    }

    /** All kinds, for tests and messages. */
    static Set<String> kinds() {
        var kinds = new LinkedHashSet<String>();
        SECRETS.forEach(rule -> kinds.add(rule.kind()));
        PERSONAL.forEach(rule -> kinds.add(rule.kind()));
        return kinds;
    }
}
