package dev.asf.changedelivery.rest;

import dev.asf.changedelivery.core.ReleaseRefusedException;
import dev.asf.changedelivery.core.application.reportproductiondeployment.ReportProductionDeploymentCommand;
import java.security.Principal;
import java.time.Instant;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** For pipelines that the platform does not know, and that deploy without a release. */
@RestController
public class DeploymentController {

    private final CommandBus commands;

    public DeploymentController(CommandBus commands) {
        this.commands = commands;
    }

    @PostMapping("/deployments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deployed(@RequestBody ProductionDeploymentRequest request, Principal user) {
        commands.push(new ReportProductionDeploymentCommand(
                request.repository(), request.commit(), request.environment(), request.deployedAt(), request.url(),
                user.getName()));
    }

    @ExceptionHandler(ReleaseRefusedException.class)
    ProblemDetail refused(ReleaseRefusedException refused) {
        var status = refused.reason() == ReleaseRefusedException.Reason.NOT_FOUND
                ? HttpStatus.NOT_FOUND
                : HttpStatus.BAD_REQUEST;
        return ProblemDetail.forStatusAndDetail(status, refused.getMessage());
    }

    /** {@code environment} may be left out: it is that of production. */
    public record ProductionDeploymentRequest(
            String repository, String commit, String environment, Instant deployedAt, String url) {}
}
