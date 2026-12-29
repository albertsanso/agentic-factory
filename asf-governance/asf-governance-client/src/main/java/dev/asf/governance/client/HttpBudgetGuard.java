package dev.asf.governance.client;

import dev.asf.governance.api.BudgetCheck;
import dev.asf.governance.api.BudgetGuard;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.security.RepeatedCall;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

public class HttpBudgetGuard implements BudgetGuard {

    private final RestClient http;

    public HttpBudgetGuard(RestClient http) {
        this.http = http;
    }

    @Override
    public Optional<BudgetCheck> check(RunId runId) {
        return RepeatedCall.of(() -> http.post()
                .uri("/runs/{id}/budget-checks", runId)
                .exchange((request, response) -> {
                    if (response.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                        return Optional.empty();
                    }
                    if (response.getStatusCode().isError()) {
                        throw response.createException();
                    }
                    return Optional.of(response.bodyTo(BudgetCheck.class));
                }));
    }
}
