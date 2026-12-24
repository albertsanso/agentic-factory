package dev.asf.workmanagement.rest;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.TaskDetails;
import dev.asf.workmanagement.core.application.findtasks.FindTasksQuery;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The tasks that the work of a work item was split into. */
@RestController
public class TaskController {

    private final QueryBus queries;

    public TaskController(QueryBus queries) {
        this.queries = queries;
    }

    /** In the order of the plan; an empty list for work that is not planned. */
    @GetMapping("/work-items/{id}/tasks")
    public List<TaskResponse> tasks(@PathVariable UUID id) {
        DomainQueryResponse<List<TaskDetails>> response = queries.push(new FindTasksQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return response.getResponse().stream().map(TaskResponse::of).toList();
    }

    /** {@code reason} is null unless the task is blocked. An agent wrote the title, and maybe the reason. */
    public record TaskResponse(
            String id,
            String title,
            String state,
            List<String> dependsOn,
            List<String> criteria,
            String reason,
            List<UUID> runs) {

        static TaskResponse of(TaskDetails details) {
            return new TaskResponse(
                    details.task().id(),
                    details.task().title(),
                    details.progress().state().name(),
                    details.task().dependsOn(),
                    details.task().criteria(),
                    details.progress().reason(),
                    details.progress().runs().stream().map(RunId::value).toList());
        }
    }
}
