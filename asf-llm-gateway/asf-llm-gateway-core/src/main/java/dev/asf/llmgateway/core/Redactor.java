package dev.asf.llmgateway.core;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import dev.asf.llmgateway.core.domain.model.RequestedTool;
import dev.asf.llmgateway.core.domain.model.ToolReply;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces secrets, and the kinds of personal data that are switched on, in the prompts and tool results of a
 * conversation with placeholders, and puts the real values back into the arguments of tool calls.
 *
 * <p>It keeps nothing between calls: the result is a pure function of the conversation, the run and the
 * configuration. The units of text (the system prompt, then each user message and tool result) are scanned in
 * order and a later one never changes an earlier one, so the redacted form of a conversation is a prefix of the
 * redacted form of every longer one. Answers of the model, tool descriptions and schemas are not touched.
 */
public class Redactor {

    /** What a request became, and how to undo it in tool calls. */
    public record Redacted(ModelRequest request, Mapping mapping, List<ModelCallUsage.Redaction> redactions) {}

    private final RedactionRules rules;

    /** @throws IllegalArgumentException if {@code personalKinds} names a kind that does not exist */
    public Redactor(Set<String> personalKinds) {
        this.rules = new RedactionRules(personalKinds);
    }

    /**
     * {@code redactions} are those of the turns after the last answer of the model: the ones that this call
     * adds. The place is the ID of the tool call, or {@code prompt}.
     */
    public Redacted redact(ModelRequest request) {
        var run = new Scan(tag(request.runId().value().toString()));
        var conversation = request.conversation();
        int lastAnswer = -1;
        for (int i = 0; i < conversation.size(); i++) {
            if (conversation.get(i).assistant() != null) {
                lastAnswer = i;
            }
        }
        var redactions = new LinkedHashSet<ModelCallUsage.Redaction>();
        var system = run.unit(request.system(), "prompt", lastAnswer < 0 ? redactions : null);
        var messages = new ArrayList<Message>();
        for (int i = 0; i < conversation.size(); i++) {
            var message = conversation.get(i);
            var report = i > lastAnswer ? redactions : null;
            if (message.user() != null) {
                messages.add(new Message(run.unit(message.user(), "prompt", report), null, null));
            } else if (message.toolOutputs() != null) {
                var replies = new ArrayList<ToolReply>();
                for (var reply : message.toolOutputs()) {
                    replies.add(new ToolReply(reply.callId(), run.unit(reply.text(), reply.callId(), report), reply.error()));
                }
                messages.add(new Message(null, null, replies));
            } else {
                messages.add(message);
            }
        }
        var redacted = new ModelRequest(
                request.runId(), system, messages, request.tools(), request.outputSchema(), request.attempt(),
                request.mayCompact());
        return new Redacted(redacted, new Mapping(run.values), List.copyOf(redactions));
    }

    /** The text of an answer as the transcript holds it. */
    public record AnswerCopy(String reasoning, String text, List<RequestedTool> toolCalls) {}

    /**
     * A copy of the answer for the transcript, with the secrets that the model wrote itself replaced: known values
     * by their placeholder, new ones by {@code [redacted:<kind>:answer]}, in the reasoning, the text and every
     * string of the arguments. Not the answer that the agent gets, which is left as it is.
     */
    public AnswerCopy redactAnswer(Mapping mapping, String reasoning, String text, List<RequestedTool> toolCalls) {
        var known = new LinkedHashMap<>(mapping.valueToPlaceholder);
        return new AnswerCopy(
                answerString(reasoning, known),
                answerString(text, known),
                toolCalls.stream()
                        .map(call -> {
                            @SuppressWarnings("unchecked")
                            var arguments = (Map<String, Object>) answerValue(call.arguments(), known);
                            return new RequestedTool(call.id(), call.name(), arguments);
                        })
                        .toList());
    }

    private Object answerValue(Object value, Map<String, String> known) {
        return switch (value) {
            case String text -> answerString(text, known);
            case Map<?, ?> map -> {
                var copy = new LinkedHashMap<Object, Object>();
                map.forEach((key, item) -> copy.put(key, answerValue(item, known)));
                yield copy;
            }
            case List<?> list -> list.stream().map(item -> answerValue(item, known)).toList();
            case null, default -> value;
        };
    }

    private String answerString(String text, Map<String, String> known) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        var out = new StringBuilder();
        var matcher = RedactionRules.PLACEHOLDER.matcher(text);
        int from = 0;
        while (matcher.find()) {
            out.append(answerSegment(text.substring(from, matcher.start()), known)).append(matcher.group());
            from = matcher.end();
        }
        return out.append(answerSegment(text.substring(from), known)).toString();
    }

    private String answerSegment(String text, Map<String, String> known) {
        if (text.isEmpty()) {
            return text;
        }
        for (var match : rules.find(text)) {
            var value = text.substring(match.start(), match.end());
            known.putIfAbsent(value, "[redacted:" + match.kind() + ":answer]");
        }
        if (known.isEmpty()) {
            return text;
        }
        var alternatives = known.keySet().stream()
                .sorted(Comparator.comparingInt(String::length).reversed())
                .map(Pattern::quote)
                .toList();
        var matcher = Pattern.compile(String.join("|", alternatives)).matcher(text);
        var out = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(out, Matcher.quoteReplacement(known.get(matcher.group())));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** The values behind the placeholders of one conversation. */
    public static final class Mapping {

        private final Map<String, String> byPlaceholder;
        private final Map<String, String> valueToPlaceholder;

        private Mapping(Map<String, String> valueToPlaceholder) {
            this.valueToPlaceholder = Map.copyOf(valueToPlaceholder);
            var reverse = new HashMap<String, String>();
            valueToPlaceholder.forEach((value, placeholder) -> reverse.put(placeholder, value));
            this.byPlaceholder = Map.copyOf(reverse);
        }

        /** The call with the real values in every string of its arguments, at any depth, but not in names. */
        public RequestedTool restore(RequestedTool call) {
            @SuppressWarnings("unchecked")
            var arguments = (Map<String, Object>) restore((Object) call.arguments());
            return new RequestedTool(call.id(), call.name(), arguments);
        }

        public String restore(String text) {
            if (text == null || byPlaceholder.isEmpty() || !text.contains("[redacted:")) {
                return text;
            }
            var matcher = RedactionRules.PLACEHOLDER.matcher(text);
            var out = new StringBuilder();
            while (matcher.find()) {
                // A placeholder that is not known, such as one of another run, stays.
                var value = byPlaceholder.getOrDefault(matcher.group(), matcher.group());
                matcher.appendReplacement(out, Matcher.quoteReplacement(value));
            }
            matcher.appendTail(out);
            return out.toString();
        }

        private Object restore(Object value) {
            return switch (value) {
                case String text -> restore(text);
                case Map<?, ?> map -> {
                    var copy = new LinkedHashMap<Object, Object>();
                    map.forEach((key, item) -> copy.put(key, restore(item)));
                    yield copy;
                }
                case List<?> list -> list.stream().map(item -> restore((Object) item)).toList();
                case null, default -> value;
            };
        }
    }

    private final class Scan {

        private final String tag;
        /** Known values and their placeholders, in order of detection. */
        private final Map<String, String> values = new LinkedHashMap<>();

        private Scan(String tag) {
            this.tag = tag;
        }

        /** Returns the redacted text; adds to {@code report} what was redacted in it, if it is not null. */
        String unit(String text, String place, Set<ModelCallUsage.Redaction> report) {
            if (text == null || text.isEmpty()) {
                return text;
            }
            // Text that is a placeholder already is left alone, and does not take part in detection.
            var out = new StringBuilder();
            var matcher = RedactionRules.PLACEHOLDER.matcher(text);
            int from = 0;
            while (matcher.find()) {
                out.append(segment(text.substring(from, matcher.start()), place, report)).append(matcher.group());
                from = matcher.end();
            }
            return out.append(segment(text.substring(from), place, report)).toString();
        }

        private String segment(String text, String place, Set<ModelCallUsage.Redaction> report) {
            if (text.isEmpty()) {
                return text;
            }
            var found = rules.find(text);
            for (var match : found) {
                var value = text.substring(match.start(), match.end());
                values.computeIfAbsent(value, _ -> "[redacted:" + match.kind() + ":" + tag + "-" + (values.size() + 1) + "]");
            }
            if (values.isEmpty()) {
                return text;
            }
            var alternatives = values.keySet().stream()
                    .sorted(Comparator.comparingInt(String::length).reversed())
                    .map(Pattern::quote)
                    .toList();
            var matcher = Pattern.compile(String.join("|", alternatives)).matcher(text);
            var out = new StringBuilder();
            while (matcher.find()) {
                var placeholder = values.get(matcher.group());
                matcher.appendReplacement(out, Matcher.quoteReplacement(placeholder));
                if (report != null) {
                    report.add(new ModelCallUsage.Redaction(place, kindOf(placeholder)));
                }
            }
            matcher.appendTail(out);
            return out.toString();
        }

        private static String kindOf(String placeholder) {
            var parts = placeholder.substring("[redacted:".length()).split(":", 2);
            return parts[0];
        }
    }

    private static String tag(String runId) {
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(runId.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 4);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
