package dev.asf.operations.rest;

import dev.asf.operations.core.application.receivealert.ReceiveAlertCommand;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Takes the body of an Alertmanager webhook. Each alert is answered for itself, so that one that is refused does
 * not hold the others back; the answer is 400 only if all of them are.
 */
@RestController
public class AlertController {

    private static final int AT_MOST = 100;

    private final CommandBus commands;

    public AlertController(CommandBus commands) {
        this.commands = commands;
    }

    @PostMapping("/alerts")
    public ResponseEntity<AlertsResponse> receive(@RequestBody Webhook body) {
        if (body.alerts() == null || body.alerts().isEmpty() || body.alerts().size() > AT_MOST) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "The body needs between 1 and " + AT_MOST + " alerts");
        }
        var answers = new ArrayList<Answer>();
        for (var alert : body.alerts()) {
            if (alert == null) {
                answers.add(new Answer(null, null, "The alert is empty"));
                continue;
            }
            var response = commands.push(new ReceiveAlertCommand(
                    alert.fingerprint(), alert.labels(), alert.annotations(), alert.startsAt(),
                    "resolved".equals(alert.status())));
            answers.add(response.isSuccess()
                    ? new Answer(alert.fingerprint(), (UUID) response.getResponse(), null)
                    : new Answer(alert.fingerprint(), null, (String) response.getResponse()));
        }
        var refused = answers.stream().allMatch(answer -> answer.refused() != null);
        return ResponseEntity.status(refused ? HttpStatus.BAD_REQUEST : HttpStatus.OK)
                .body(new AlertsResponse(answers));
    }

    /** What Alertmanager sends, as far as it counts here. */
    public record Webhook(List<SentAlert> alerts) {}

    public record SentAlert(
            String status,
            String fingerprint,
            Map<String, String> labels,
            Map<String, String> annotations,
            Instant startsAt) {}

    public record AlertsResponse(List<Answer> alerts) {}

    public record Answer(String fingerprint, UUID incident, String refused) {}
}
