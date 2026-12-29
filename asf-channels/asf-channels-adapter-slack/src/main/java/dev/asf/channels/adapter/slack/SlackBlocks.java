package dev.asf.channels.adapter.slack;

import dev.asf.channels.core.DecisionOpening;
import dev.asf.channels.core.domain.model.MessageContent;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Block Kit for messages and dialogs. Every text that is not one of this class is {@code plain_text} and escaped, so
 * that nothing that a person wrote is read as markup or mentions anybody.
 */
final class SlackBlocks {

    static final String APPROVE = "approve";
    static final String CHANGES = "changes";
    static final String DECIDE_VIEW = "decide";

    private static final int HEADER_LENGTH = 150;

    private SlackBlocks() {}

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** The text of the notification of a message, which Slack reads as markup. */
    static String summary(MessageContent content) {
        return escape(content.title() == null ? content.headline() : content.headline() + ": " + content.title());
    }

    static List<Object> message(MessageContent content) {
        var blocks = new ArrayList<Object>();
        blocks.add(Map.of("type", "header", "text", plain(shortened(content.headline(), HEADER_LENGTH))));
        if (content.title() != null) {
            blocks.add(section(content.title()));
        }
        if (!content.facts().isEmpty()) {
            blocks.add(section(String.join("\n", content.facts())));
        }
        var buttons = new ArrayList<Object>();
        if (content.decide() != null) {
            var value = content.decide().gateId() + " " + content.decide().digest();
            if (!content.decide().needsSignature()) {
                buttons.add(Map.of(
                        "type", "button", "action_id", APPROVE, "style", "primary", "value", value,
                        "text", plain("Approve")));
            }
            buttons.add(Map.of(
                    "type", "button", "action_id", CHANGES, "value", value, "text", plain("Request changes")));
        }
        for (int i = 0; i < content.links().size(); i++) {
            var link = content.links().get(i);
            buttons.add(Map.of(
                    "type", "button", "action_id", "link_" + i, "url", link.url(), "text", plain(link.label())));
        }
        if (!buttons.isEmpty()) {
            blocks.add(Map.of("type", "actions", "elements", buttons));
        }
        return blocks;
    }

    /** The dialog that confirms an approval, or asks for the changes. {@code metadata} comes back with it. */
    static Map<String, Object> dialog(DecisionOpening.Dialog opening, boolean approve, String metadata) {
        var blocks = new ArrayList<Object>();
        blocks.add(section(opening.title()));
        blocks.add(section("Risk tier: " + opening.tier() + "\nPoints that need attention: " + opening.attention()));
        // The address is the factory's own; only the label of a link is shown.
        blocks.add(Map.of("type", "section", "text", Map.of(
                "type", "mrkdwn", "text", "<" + escape(opening.link()) + "|Open the change in the factory>")));
        if (opening.roles().size() == 1) {
            blocks.add(section("You decide as: " + opening.roles().getFirst()));
        } else {
            var options = opening.roles().stream()
                    .map(role -> Map.of("text", plain(role), "value", role))
                    .toList();
            blocks.add(Map.of(
                    "type", "input", "block_id", "role", "label", plain("Decide as"),
                    "element", Map.of(
                            "type", "static_select", "action_id", "role", "options", options,
                            "initial_option", options.getFirst())));
        }
        if (!approve) {
            blocks.add(Map.of(
                    "type", "input", "block_id", "comment", "label", plain("What should change?"),
                    "hint", plain("What you write here passes through Slack."),
                    "element", Map.of(
                            "type", "plain_text_input", "action_id", "comment", "multiline", true,
                            "max_length", 3000)));
        }
        return Map.of(
                "type", "modal",
                "callback_id", DECIDE_VIEW,
                "private_metadata", metadata,
                "title", plain(approve ? "Approve" : "Request changes"),
                "submit", plain(approve ? "Approve" : "Send"),
                "close", plain("Cancel"),
                "blocks", blocks);
    }

    /** A dialog that only says something. */
    static Map<String, Object> notice(String text) {
        return Map.of(
                "type", "modal",
                "title", plain("Factory"),
                "close", plain("Close"),
                "blocks", List.of(section(text)));
    }

    private static Object section(String text) {
        return Map.of("type", "section", "text", plain(text));
    }

    private static Map<String, Object> plain(String text) {
        return Map.of("type", "plain_text", "text", escape(text));
    }

    private static String shortened(String text, int length) {
        // Room for what escaping adds.
        return escape(text).length() <= length ? text : text.substring(0, length - 20) + "…";
    }
}
