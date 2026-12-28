package dev.asf.channels.adapter.slack;

import dev.asf.channels.core.ChatFailure;
import dev.asf.channels.core.DecisionOpening;
import dev.asf.channels.core.application.decide.DecideCommand;
import dev.asf.channels.core.application.opendecision.OpenDecisionQuery;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.QueryBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

/**
 * What people do in Slack: a button opens a dialog, and the dialog decides. An envelope can arrive twice; a repeated
 * decision is refused by the gate, so nothing is kept about them.
 */
public class SlackInteractions {

    static final String UNKNOWN = "This account is not known to the factory.";
    private static final String BEING_RECORDED = "Being recorded…";
    private static final String RECORDED = "Done. Your decision is recorded.";
    private static final String FAILED = "The factory could not record this. Look at the gate in the factory.";

    private static final Logger log = LoggerFactory.getLogger(SlackInteractions.class);

    private final SlackApi api;
    private final CommandBus commands;
    private final QueryBus queries;
    private final Runnable decided;

    /** {@code decided} is run after each decision, so that the messages are corrected soon. */
    public SlackInteractions(SlackApi api, CommandBus commands, QueryBus queries, Runnable decided) {
        this.api = api;
        this.commands = commands;
        this.queries = queries;
        this.decided = decided;
    }

    /**
     * What goes back with the acknowledgement of an envelope, or null. It must not take long: it answers without asking
     * anything.
     */
    Object immediateAnswer(JsonNode payload) {
        return isDecision(payload)
                ? Map.of("response_action", "update", "view", SlackBlocks.notice(BEING_RECORDED))
                : null;
    }

    /** {@code team} is the workspace of the bot token. */
    void handle(JsonNode payload, String team) {
        var user = payload.path("user");
        var account = user.path("id").asString("");
        // Another workspace counts as an account that nobody has.
        var here = team.equals(payload.path("team").path("id").asString(""))
                && team.equals(user.path("team_id").asString(team));
        try {
            if ("block_actions".equals(payload.path("type").asString(""))) {
                open(payload, here ? account : null);
            } else if (isDecision(payload)) {
                decide(payload, here ? account : null);
            }
        } catch (ChatFailure e) {
            log.warn("A dialog was not shown: {}", e.getMessage());
        }
    }

    private static boolean isDecision(JsonNode payload) {
        return "view_submission".equals(payload.path("type").asString(""))
                && SlackBlocks.DECIDE_VIEW.equals(payload.path("view").path("callback_id").asString(""));
    }

    private void open(JsonNode payload, String account) {
        var action = payload.path("actions").path(0);
        var id = action.path("action_id").asString("");
        var approve = SlackBlocks.APPROVE.equals(id);
        if (!approve && !SlackBlocks.CHANGES.equals(id)) {
            return;
        }
        var value = action.path("value").asString("").split(" ");
        if (value.length != 2) {
            return;
        }
        var trigger = payload.path("trigger_id").asString("");
        if (account == null) {
            show(trigger, SlackBlocks.notice(UNKNOWN));
            return;
        }
        var response = queries.push(new OpenDecisionQuery(account, UUID.fromString(value[0])));
        switch ((DecisionOpening) response.getResponse()) {
            case DecisionOpening.Refused refused -> show(trigger, SlackBlocks.notice(refused.message()));
            case DecisionOpening.Dialog dialog -> {
                var metadata = new LinkedHashMap<String, Object>();
                metadata.put("gate", value[0]);
                // The digest of the message: an approval counts for what the person was told about.
                metadata.put("digest", value[1]);
                metadata.put("approve", approve);
                metadata.put("role", dialog.roles().getFirst());
                show(trigger, SlackBlocks.dialog(dialog, approve, api.json().writeValueAsString(metadata)));
            }
        }
    }

    private void show(String trigger, Object view) {
        api.call("views.open", Map.of("trigger_id", trigger, "view", view));
    }

    private void decide(JsonNode payload, String account) {
        var view = payload.path("view");
        String outcome;
        if (account == null) {
            outcome = UNKNOWN;
        } else {
            try {
                var metadata = api.json().readTree(view.path("private_metadata").asString("{}"));
                var values = view.path("state").path("values");
                var approve = metadata.path("approve").asBoolean(false);
                var role = values.path("role").path("role").path("selected_option").path("value")
                        .asString(metadata.path("role").asString(""));
                var response = commands.push(new DecideCommand(
                        account,
                        UUID.fromString(metadata.path("gate").asString("")),
                        metadata.path("digest").asString(""),
                        role,
                        approve,
                        approve ? null : values.path("comment").path("comment").path("value").asString("")));
                outcome = response.isSuccess() ? RECORDED : String.valueOf(response.getResponse());
                decided.run();
            } catch (RuntimeException e) {
                log.error("A decision from Slack failed", e);
                outcome = FAILED;
            }
        }
        api.call("views.update", Map.of("view_id", view.path("id").asString(""), "view", SlackBlocks.notice(outcome)));
    }
}
