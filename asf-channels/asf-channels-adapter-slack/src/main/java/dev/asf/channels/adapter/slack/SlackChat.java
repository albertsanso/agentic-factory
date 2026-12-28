package dev.asf.channels.adapter.slack;

import dev.asf.channels.core.ChatFailure;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.port.Chat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Direct messages: a post to a member ID opens the conversation of the app with that person. */
public class SlackChat implements Chat {

    private final SlackApi api;

    public SlackChat(SlackApi api) {
        this.api = api;
    }

    @Override
    public ChatRef post(String account, MessageContent content) {
        var body = body(account, content);
        body.put("unfurl_links", false);
        body.put("unfurl_media", false);
        var answer = api.call("chat.postMessage", body);
        var channel = answer.path("channel").asString("");
        var ts = answer.path("ts").asString("");
        if (channel.isEmpty() || ts.isEmpty()) {
            throw ChatFailure.temporary("Slack took a message and did not say where it is");
        }
        return new ChatRef(channel, ts);
    }

    @Override
    public void update(ChatRef message, MessageContent content) {
        var body = body(message.channel(), content);
        body.put("ts", message.id());
        api.call("chat.update", body);
    }

    private static Map<String, Object> body(String channel, MessageContent content) {
        var body = new LinkedHashMap<String, Object>();
        body.put("channel", channel);
        body.put("text", SlackBlocks.summary(content));
        body.put("blocks", SlackBlocks.message(content));
        return body;
    }
}
