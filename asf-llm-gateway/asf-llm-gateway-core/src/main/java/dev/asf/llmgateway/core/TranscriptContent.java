package dev.asf.llmgateway.core;

import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.llmgateway.core.domain.model.Message;
import dev.asf.llmgateway.core.domain.model.ModelAnswer;
import dev.asf.llmgateway.core.domain.model.ModelRequest;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds what a model call said for the transcript of its attempt: the turns that are new since the last answer
 * of the model (the system prompt too, if no answer precedes them) and the answer, as JSON in a neutral form. A
 * summary also says before which turn it replaces all turns for the model: the index at which the caller appends it.
 * Nothing here logs content.
 */
public final class TranscriptContent {

    /** Above this many bytes of UTF-8 the content is replaced by the reason why it is missing. */
    static final int MAX_BYTES = 5 * 1024 * 1024;

    private TranscriptContent() {}

    /**
     * @param request the redacted request that was sent
     * @param answer the copy of the answer, or null if none arrived
     * @return null if the caller named no attempt
     */
    public static ModelCallUsage.Content of(ModelRequest request, ModelAnswer original, Redactor.AnswerCopy answer) {
        if (request.attempt() == null) {
            return null;
        }
        int firstTurn = firstTurn(request.conversation());
        var body = new LinkedHashMap<String, Object>();
        if (firstTurn == 0) {
            body.put("system", request.system());
        }
        body.put("turns", request.conversation().subList(firstTurn, request.conversation().size()).stream()
                .map(TranscriptContent::turn)
                .toList());
        body.put(
                "answer",
                original == null ? null : answer(original, answer, request.conversation().size()));
        var json = new StringBuilder();
        Json.write(json, body);
        if (json.length() > MAX_BYTES / 4 && json.toString().getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return omitted(request, "content over the limit of " + MAX_BYTES + " bytes");
        }
        return new ModelCallUsage.Content(request.attempt(), firstTurn, null, json.toString());
    }

    /** For a call whose content cannot be recorded; says why, never what. */
    public static ModelCallUsage.Content omitted(ModelRequest request, String reason) {
        if (request.attempt() == null) {
            return null;
        }
        return new ModelCallUsage.Content(request.attempt(), firstTurn(request.conversation()), reason, null);
    }

    /** The turns after the last answer of the model are the new ones. */
    static int firstTurn(List<Message> conversation) {
        int last = -1;
        for (int i = 0; i < conversation.size(); i++) {
            if (conversation.get(i).assistant() != null) {
                last = i;
            }
        }
        return last + 1;
    }

    private static Map<String, Object> turn(Message message) {
        var turn = new LinkedHashMap<String, Object>();
        if (message.user() != null) {
            turn.put("user", message.user());
        } else if (message.toolOutputs() != null) {
            turn.put("toolOutputs", message.toolOutputs().stream()
                    .map(reply -> {
                        var output = new LinkedHashMap<String, Object>();
                        output.put("callId", reply.callId());
                        output.put("text", reply.text());
                        output.put("error", reply.error());
                        return output;
                    })
                    .toList());
        }
        return turn;
    }

    private static Map<String, Object> answer(ModelAnswer original, Redactor.AnswerCopy copy, int index) {
        var answer = new LinkedHashMap<String, Object>();
        answer.put("model", original.model());
        answer.put("outcome", original.outcome().name());
        answer.put("reasoning", copy.reasoning());
        // A failed summary has no text worth keeping: what the model wrote instead of it was not used.
        answer.put("text", original.outcome() == ModelAnswer.Outcome.NOT_COMPACTED ? null : copy.text());
        if (original.outcome() == ModelAnswer.Outcome.COMPACTED) {
            answer.put("replacesTurnsBefore", index);
        }
        answer.put("toolCalls", copy.toolCalls().stream()
                .map(call -> {
                    var item = new LinkedHashMap<String, Object>();
                    item.put("id", call.id());
                    item.put("name", call.name());
                    item.put("arguments", call.arguments());
                    return item;
                })
                .toList());
        return answer;
    }

    /** Just enough JSON to write maps, lists, strings, numbers and booleans. */
    static final class Json {

        private Json() {}

        static void write(StringBuilder out, Object value) {
            switch (value) {
                case null -> out.append("null");
                case String text -> string(out, text);
                case Boolean flag -> out.append(flag);
                case Number number -> out.append(number);
                case Map<?, ?> map -> {
                    out.append('{');
                    var first = true;
                    for (var entry : new ArrayList<>(map.entrySet())) {
                        if (!first) {
                            out.append(',');
                        }
                        first = false;
                        string(out, String.valueOf(entry.getKey()));
                        out.append(':');
                        write(out, entry.getValue());
                    }
                    out.append('}');
                }
                case Iterable<?> list -> {
                    out.append('[');
                    var first = true;
                    for (var item : list) {
                        if (!first) {
                            out.append(',');
                        }
                        first = false;
                        write(out, item);
                    }
                    out.append(']');
                }
                default -> string(out, String.valueOf(value));
            }
        }

        private static void string(StringBuilder out, String text) {
            out.append('"');
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                switch (c) {
                    case '"' -> out.append("\\\"");
                    case '\\' -> out.append("\\\\");
                    case '\n' -> out.append("\\n");
                    case '\r' -> out.append("\\r");
                    case '\t' -> out.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            out.append(String.format("\\u%04x", (int) c));
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
            out.append('"');
        }
    }
}
