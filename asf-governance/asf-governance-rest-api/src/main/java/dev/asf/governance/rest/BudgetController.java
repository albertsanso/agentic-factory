package dev.asf.governance.rest;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.core.BudgetRejection;
import dev.asf.governance.core.BudgetStatus;
import dev.asf.governance.core.BudgetView;
import dev.asf.governance.core.application.checkbudget.CheckBudgetCommand;
import dev.asf.governance.core.application.findbudget.FindBudgetQuery;
import dev.asf.governance.core.application.setbudget.SetBudgetCommand;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.math.BigDecimal;
import java.util.UUID;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Budgets: checked by the LLM gateway, shown to and set by people. */
@RestController
public class BudgetController {

    private final CommandBus commands;
    private final QueryBus queries;

    public BudgetController(CommandBus commands, QueryBus queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @PostMapping("/runs/{id}/budget-checks")
    public BudgetCheck check(@PathVariable UUID id) {
        var response = commands.push(new CheckBudgetCommand(new RunId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var status = (BudgetStatus) response.getResponse();
        return new BudgetCheck(
                status.runBudgetUsd(), status.runCostUsd(), status.workItemBudgetUsd(), status.workItemCostUsd());
    }

    @GetMapping("/work-items/{id}/budget")
    public BudgetResponse get(@PathVariable UUID id) {
        DomainQueryResponse<BudgetView> response = queries.push(new FindBudgetQuery(new WorkItemId(id)));
        if (!response.isSuccess()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        var budget = response.getResponse();
        return new BudgetResponse(
                budget.workItemBudgetUsd(),
                budget.runBudgetUsd(),
                budget.costUsd(),
                budget.costComplete(),
                budget.leftUsd());
    }

    @PutMapping("/work-items/{id}/budget")
    public BudgetResponse set(@PathVariable UUID id, @RequestBody BudgetRequest request) {
        var response = commands.push(
                new SetBudgetCommand(new WorkItemId(id), request.workItemBudgetUsd(), request.runBudgetUsd()));
        if (!response.isSuccess()) {
            throw switch ((BudgetRejection) response.getResponse()) {
                case BudgetRejection.UnknownWorkItem() -> new ResponseStatusException(HttpStatus.NOT_FOUND);
                case BudgetRejection.InvalidAmount(var reason) ->
                    new ResponseStatusException(HttpStatus.BAD_REQUEST, reason);
            };
        }
        return get(id);
    }

    public record BudgetRequest(BigDecimal workItemBudgetUsd, BigDecimal runBudgetUsd) {}

    public record BudgetResponse(
            BigDecimal workItemBudgetUsd,
            BigDecimal runBudgetUsd,
            BigDecimal costUsd,
            boolean costComplete,
            BigDecimal leftUsd) {}
}
