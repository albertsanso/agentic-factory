package dev.asf.orchestrator.rest;

import dev.asf.orchestrator.dbos.FailedTransitions;
import dev.asf.orchestrator.dbos.FailedTransitions.FailedTransition;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** For operators: transitions whose workflow failed, and their retry. */
@RestController
public class FailedTransitionController {

    private final FailedTransitions transitions;

    public FailedTransitionController(FailedTransitions transitions) {
        this.transitions = transitions;
    }

    @GetMapping("/transitions/failed")
    public List<FailedTransition> failed() {
        return transitions.list();
    }

    @PostMapping("/transitions/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void retry(@PathVariable String id, Principal caller) {
        switch (transitions.retry(id, caller.getName())) {
            case STARTED -> {}
            case UNKNOWN -> throw new ResponseStatusException(HttpStatus.NOT_FOUND);
            case NOT_FAILED -> throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }
}
