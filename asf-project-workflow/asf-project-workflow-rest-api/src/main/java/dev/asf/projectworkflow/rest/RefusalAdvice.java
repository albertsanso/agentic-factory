package dev.asf.projectworkflow.rest;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

/** Says why something about projects was refused, which the default answer leaves out. People read it in the portal. */
@RestControllerAdvice(
        assignableTypes = {
            ProjectController.class, ProjectDraftController.class, WorkflowTemplateController.class,
            WorkflowDraftController.class, WorkflowVersionController.class
        })
class RefusalAdvice {

    @ExceptionHandler
    ResponseEntity<ProblemDetail> refused(ResponseStatusException refusal) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(refusal.getStatusCode(), refusal.getReason()))
                .build();
    }
}
