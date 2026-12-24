package dev.asf.projectworkflow.rest;

import dev.asf.projectworkflow.core.DraftRejection;
import dev.asf.projectworkflow.core.application.deleteprojectdraft.DeleteProjectDraftCommand;
import dev.asf.projectworkflow.core.application.findprojectdraft.FindProjectDraftQuery;
import dev.asf.projectworkflow.core.application.saveprojectdraft.SaveProjectDraftCommand;
import dev.asf.projectworkflow.core.domain.model.ProjectDraft;
import java.security.Principal;
import java.time.Instant;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Keeps what operators have entered for projects that do not exist yet. All of them share the drafts. */
@RestController
public class ProjectDraftController {

    private final CommandBus commands;
    private final QueryBus queries;
    private final JsonMapper json;

    public ProjectDraftController(CommandBus commands, QueryBus queries, JsonMapper json) {
        this.commands = commands;
        this.queries = queries;
        this.json = json;
    }

    @GetMapping("/project-drafts/{key}")
    public DraftResponse get(@PathVariable String key) {
        DomainQueryResponse<ProjectDraft> response = queries.push(new FindProjectDraftQuery(key));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND, "There is no draft of a project '%s'".formatted(key));
        }
        var draft = response.getResponse();
        return new DraftResponse(
                draft.key().value(), json.readTree(draft.content()), draft.changedBy(), draft.changedAt());
    }

    /** The body is any JSON object: the entries of a form, which nothing checks before the setup is confirmed. */
    @PutMapping("/project-drafts/{key}")
    public ResponseEntity<Void> save(@PathVariable String key, @RequestBody JsonNode content, Principal caller) {
        if (!content.isObject()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A draft must be a JSON object");
        }
        var response = commands.push(
                new SaveProjectDraftCommand(key, json.writeValueAsString(content), caller.getName()));
        if (response.isSuccess()) {
            return ResponseEntity.noContent().build();
        }
        throw switch ((DraftRejection) response.getResponse()) {
            case INVALID_KEY -> new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "'%s' cannot be the key of a project".formatted(key));
            case TOO_LARGE -> new ResponseStatusException(
                    HttpStatus.CONTENT_TOO_LARGE, "A draft holds at most 64 KB");
            case PROJECT_EXISTS -> new ResponseStatusException(
                    HttpStatus.CONFLICT, "The project '%s' exists already".formatted(key));
        };
    }

    /** Also succeeds if there is none. */
    @DeleteMapping("/project-drafts/{key}")
    public ResponseEntity<Void> delete(@PathVariable String key) {
        commands.push(new DeleteProjectDraftCommand(key));
        return ResponseEntity.noContent().build();
    }

    public record DraftResponse(String key, JsonNode content, String changedBy, Instant changedAt) {}
}
