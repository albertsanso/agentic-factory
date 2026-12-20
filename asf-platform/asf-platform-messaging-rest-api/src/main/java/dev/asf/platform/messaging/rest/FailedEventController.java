package dev.asf.platform.messaging.rest;

import dev.asf.platform.messaging.FailedEvents;
import dev.asf.platform.messaging.FailedEvents.FailedEvent;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For operators: events that were set aside, and their replay. */
@RestController
public class FailedEventController {

    private final FailedEvents events;

    public FailedEventController(FailedEvents events) {
        this.events = events;
    }

    @GetMapping("/events/failed")
    public List<FailedEvent> failed() {
        return events.list();
    }

    @PostMapping("/events/{eventId}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void replay(@PathVariable UUID eventId, java.security.Principal caller) {
        switch (events.replay(eventId, caller.getName())) {
            case REPLAYED -> {}
            case UNKNOWN -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case NOT_SET_ASIDE -> throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }
}
