package dev.asf.operations.core.application.receivealert;

import dev.asf.operations.core.domain.model.Alert;
import dev.asf.operations.core.domain.model.Incident;
import dev.asf.operations.core.domain.port.IncidentRepository;
import dev.asf.operations.core.domain.port.RepositoryNames;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ReceiveAlertCommandHandler extends DomainCommandHandler<ReceiveAlertCommand> {

    private static final int ENTRIES = 50;
    private static final int NAME = 200;
    private static final int VALUE = 2000;

    private final IncidentRepository incidents;
    private final RepositoryNames repositories;
    private final Clock clock;

    public ReceiveAlertCommandHandler(IncidentRepository incidents, RepositoryNames repositories, Clock clock) {
        this.incidents = incidents;
        this.repositories = repositories;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(ReceiveAlertCommand command) {
        var repository = command.labels().get("repository");
        if (repository == null || repository.isBlank()) {
            return DomainCommandResponse.failResponse("The alert names no repository in its label 'repository'");
        }
        if (!repositories.all().contains(repository)) {
            return DomainCommandResponse.failResponse("The repository of the alert is not configured");
        }
        var now = clock.instant();
        var labels = bounded(command.labels());
        var alert = new Alert(
                fingerprint(command.fingerprint(), labels),
                labels,
                bounded(command.annotations()),
                command.startsAt(),
                command.resolved() ? now : null);
        // Twice is enough: after a lost race the incident that won is there, unless it was closed since.
        for (int attempt = 0; attempt < 3; attempt++) {
            var open = incidents.findOpen(repository, alert.fingerprint()).orElse(null);
            if (open != null) {
                open.receive(alert);
                if (incidents.update(open)) {
                    return DomainCommandResponse.successResponse(open.id());
                }
            } else if (command.resolved()) {
                return DomainCommandResponse.successResponse(null);
            } else {
                var incident = Incident.open(UUID.randomUUID(), repository, alert, now);
                if (incidents.add(incident)) {
                    return DomainCommandResponse.successResponse(incident.id());
                }
            }
        }
        throw new IllegalStateException("The incident of the alert keeps changing");
    }

    /** As sent, or made from the labels, which say which alert it is. */
    private static String fingerprint(String sent, Map<String, String> labels) {
        if (sent != null && !sent.isBlank() && sent.length() <= NAME && sent.indexOf('\0') < 0) {
            return sent;
        }
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            new TreeMap<>(labels).forEach((name, value) ->
                    digest.update((name + '\0' + value + '\0').getBytes(StandardCharsets.UTF_8)));
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
    }

    /** A sender chooses how much it sends, not how much is kept. */
    private static Map<String, String> bounded(Map<String, String> entries) {
        var kept = new LinkedHashMap<String, String>();
        new TreeMap<>(entries).forEach((name, value) -> {
            if (kept.size() < ENTRIES && value != null) {
                kept.put(cut(name, NAME), cut(value, VALUE));
            }
        });
        return kept;
    }

    private static String cut(String text, int length) {
        var clean = text.replace("\0", "");
        return clean.length() <= length ? clean : clean.substring(0, length);
    }
}
