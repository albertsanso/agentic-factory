package dev.asf.controlplane;

import dev.asf.platform.portal.PortalConfiguration;
import dev.asf.platform.security.Exposure;
import dev.asf.platform.security.ServiceName;
import dev.asf.platform.web.AccessRules;
import dev.asf.platform.web.ServiceCallers;
import dev.asf.platform.web.TokenAuthenticator;
import dev.asf.platform.web.TokenSecurity;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.web.server.Ssl;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;

/** Who may call the control plane: the three processes that need it, and the users of the public API. */
@Configuration(proxyBeanMethods = false)
@Import({TokenSecurity.class, PortalConfiguration.class})
class SecurityConfiguration {

    /** Also says who may decide gates. */
    @Bean
    ApiUsers apiUsers(@Value("${asf.users-file}") String usersFile) {
        return ApiUsers.read(Path.of(usersFile));
    }

    /** Primary, as the users alone authenticate tokens too. */
    @Bean
    @Primary
    TokenAuthenticator callers(
            @Value("${asf.service-public-keys-dir}") String publicKeys, ApiUsers users, Clock clock) {
        var services = ServiceCallers.read(
                Path.of(publicKeys),
                ServiceName.CONTROL_PLANE,
                Set.of(ServiceName.AGENT_WORKER, ServiceName.TOOL_GATEWAY, ServiceName.LLM_GATEWAY),
                clock);
        return token -> token.startsWith(ApiUsers.PREFIX)
                ? users.authenticate(token)
                : services.authenticate(token);
    }

    @Bean
    AccessRules accessRules() {
        var agentWorker = ServiceCallers.authority(ServiceName.AGENT_WORKER);
        var toolGateway = ServiceCallers.authority(ServiceName.TOOL_GATEWAY);
        var llmGateway = ServiceCallers.authority(ServiceName.LLM_GATEWAY);
        var requester = ApiUsers.Role.REQUESTER.authority();
        var operator = ApiUsers.Role.OPERATOR.authority();
        var auditor = ApiUsers.Role.AUDITOR.authority();
        var monitor = ApiUsers.Role.MONITOR.authority();
        return requests -> requests
                // The processes of the factory.
                .requestMatchers(HttpMethod.POST, "/runs/claim").hasAuthority(agentWorker)
                .requestMatchers(HttpMethod.PUT, "/runs/*/attempts/*/lease").hasAuthority(agentWorker)
                .requestMatchers(
                        HttpMethod.POST,
                        "/runs/*/attempts/*/succeeded",
                        "/runs/*/attempts/*/failed",
                        "/runs/*/attempts/*/defects-found")
                .hasAuthority(agentWorker)
                .requestMatchers(HttpMethod.POST, "/run-grants").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.PUT, "/runs/*/attempts/*/workspace").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.POST, "/runs/*/attempts/*/start", "/runs/*/attempts/*/start/merge")
                .hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.POST, "/runs/*/attempts/*/tool-calls").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.PUT, "/runs/*/attempts/*/tool-calls/*/outcome").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.POST, "/runs/*/attempts/*/context-pack").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.PUT, "/runs/*/model-calls/*").hasAuthority(llmGateway)
                .requestMatchers(HttpMethod.POST, "/runs/*/budget-checks").hasAuthority(llmGateway)
                // Tools of external servers: what the tool gateway reports and reads.
                .requestMatchers(HttpMethod.PUT, "/tool-servers/*/observation").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.GET, "/external-tool-definitions/*").hasAuthority(toolGateway)
                .requestMatchers(HttpMethod.GET, "/external-tools").hasAnyAuthority(requester, operator, auditor)
                // Who may approve is up to agent execution, which asks for the approver role security; operators may
                // withdraw too.
                .requestMatchers(
                        HttpMethod.POST, "/external-tools/*/approvals", "/external-tools/*/withdrawals")
                .hasAnyAuthority(requester, operator)
                // The portal: its files say nothing about the factory, and /session checks the token by itself.
                .requestMatchers(HttpMethod.GET, "/", "/portal", "/portal/**").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/", "/portal", "/portal/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/session").permitAll()
                .requestMatchers(HttpMethod.DELETE, "/session").permitAll()
                .requestMatchers(HttpMethod.GET, "/session").hasAnyAuthority(requester, operator, auditor)
                // Only with a session, which the endpoint checks: a token does not sign.
                .requestMatchers(HttpMethod.POST, "/signatures").hasAnyAuthority(requester, operator, auditor)
                // A monitoring system, which may call nothing else.
                .requestMatchers(HttpMethod.POST, "/alerts").hasAuthority(monitor)
                // The public API.
                .requestMatchers(HttpMethod.POST, "/intents", "/intents/similar", "/pull-request-reviews",
                        "/test-generations", "/build-diagnoses")
                .hasAnyAuthority(requester, operator)
                // Stopping is for operators and security approvers, who may be requesters, and reviewing merged
                // changes for code owners; governance checks which of them the caller is.
                .requestMatchers(HttpMethod.POST, "/automatic-merging/stop", "/work-items/*/merge-sample")
                .hasAnyAuthority(requester, operator)
                // Who may approve a runbook is up to operations, which asks for the approver role security.
                .requestMatchers(HttpMethod.POST, "/runbooks/*/*/approvals").hasAnyAuthority(requester, operator)
                // Who may act on an incident is up to operations, which asks for the approver role on-call.
                .requestMatchers(HttpMethod.POST, "/incidents/*/close", "/incidents/*/hotfix")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.POST, "/automatic-merging/resume").hasAuthority(operator)
                .requestMatchers(
                        HttpMethod.GET,
                        "/repositories",
                        "/overview",
                        "/delivery-figures",
                        "/delivery-figures/work-items",
                        "/work-items",
                        "/work-items/*",
                        "/work-items/*/changes",
                        "/work-items/*/tasks",
                        "/work-items/*/reports",
                        "/work-items/*/usage",
                        "/work-items/*/budget",
                        "/work-items/*/risk",
                        "/work-items/*/pull-request",
                        "/build-failures",
                        "/work-items/*/review",
                        "/work-items/*/release",
                        "/work-items/*/diagnosis",
                        "/work-items/*/gates",
                        "/work-items/*/specifications",
                        "/work-items/*/verifications",
                        "/work-items/*/preview",
                        "/work-items/*/merge-sample",
                        "/merge-samples",
                        "/automatic-merging",
                        "/gates",
                        "/gates/*")
                .hasAnyAuthority(requester, operator, auditor)
                // Which version of each agent new work gets.
                .requestMatchers(HttpMethod.GET, "/agents").hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(HttpMethod.GET, "/agents/*/releases").hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.POST, "/agents/*/releases").hasAuthority(operator)
                // How they do, which names the repositories of canaries, and what waits for an operator.
                .requestMatchers(
                        HttpMethod.GET, "/agent-versions", "/agents/*", "/agents/*/canaries/*/comparison")
                .hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.GET, "/agent-decisions").hasAuthority(operator)
                // Their prompts, and publishing a version. Who may approve one is up to agent execution.
                .requestMatchers(HttpMethod.GET, "/agents/*/versions/*").hasAnyAuthority(operator, auditor)
                .requestMatchers(
                        HttpMethod.POST,
                        "/agent-version-checks",
                        "/agents/*/versions",
                        "/agents/*/versions/*/approve",
                        "/agents/*/versions/*/decline")
                .hasAuthority(operator)
                .requestMatchers(HttpMethod.GET, "/agents/*/canaries").hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.POST, "/agents/*/canaries", "/agents/*/canaries/*/withdraw")
                .hasAuthority(operator)
                .requestMatchers(HttpMethod.POST, "/evaluations", "/evaluations/*/stop").hasAuthority(operator)
                .requestMatchers(HttpMethod.GET, "/evaluations", "/evaluations/*").hasAnyAuthority(operator, auditor)
                .requestMatchers(
                        HttpMethod.GET,
                        "/policies",
                        "/policies/*",
                        "/policies/*/comparison",
                        "/policy-activations")
                .hasAnyAuthority(requester, operator, auditor)
                // Projects: read by those who have access to them, set up and changed by operators.
                .requestMatchers(HttpMethod.GET, "/campaigns", "/campaigns/*").hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.POST, "/campaigns", "/campaigns/*/search", "/campaigns/*/start",
                        "/campaigns/*/stop", "/campaigns/*/resume", "/campaigns/*/end", "/campaigns/*/leave-out")
                .hasAuthority(operator)
                .requestMatchers(HttpMethod.PUT, "/campaigns/*", "/campaigns/*/targets").hasAuthority(operator)
                .requestMatchers(HttpMethod.GET, "/projects", "/projects/*", "/workflow-templates")
                .hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(HttpMethod.POST, "/projects", "/project-checks").hasAuthority(operator)
                .requestMatchers(HttpMethod.PUT, "/projects/*").hasAuthority(operator)
                // Requirements: read by those who have access to the project, written by those who may submit to it.
                .requestMatchers(HttpMethod.GET, "/projects/*/requirements", "/projects/*/requirements/*")
                .hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(
                        HttpMethod.POST,
                        "/projects/*/requirements",
                        "/projects/*/requirements/*/versions",
                        "/projects/*/requirements/*/start")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.PATCH, "/projects/*/requirements/*").hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.PUT, "/projects/*/requirements/*/versions/*/split")
                .hasAnyAuthority(requester, operator)
                // Iterations: as requirements. Who may decide about a scope is up to the approver roles of the project.
                .requestMatchers(
                        HttpMethod.GET, "/projects/*/iterations", "/projects/*/iterations/*", "/scope-approvals")
                .hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(
                        HttpMethod.POST,
                        "/projects/*/iterations",
                        "/projects/*/iterations/*/submit",
                        "/projects/*/iterations/*/approve",
                        "/projects/*/iterations/*/refuse",
                        "/projects/*/iterations/*/start",
                        "/projects/*/iterations/*/end",
                        "/projects/*/iterations/*/close",
                        "/projects/*/iterations/*/impact",
                        "/projects/*/iterations/*/proposals",
                        "/projects/*/iterations/*/changes",
                        "/projects/*/iterations/*/changes/*/approve",
                        "/projects/*/iterations/*/changes/*/refuse")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.PUT, "/projects/*/iterations/*").hasAnyAuthority(requester, operator)
                // Releases: as requirements. Who may sign them off is up to the approver roles of the project.
                .requestMatchers(
                        HttpMethod.GET, "/projects/*/releases", "/projects/*/releases/*", "/release-approvals",
                        "/deployment-checks", "/incidents", "/incidents/*", "/runbooks",
                        "/projects/*/releases/*/audit-pack", "/projects/*/releases/*/traceability")
                .hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(
                        HttpMethod.POST,
                        "/projects/*/releases",
                        "/projects/*/releases/*/read",
                        "/projects/*/releases/*/cancel",
                        "/projects/*/releases/*/statements",
                        "/projects/*/releases/*/submit",
                        "/projects/*/releases/*/take-back",
                        "/projects/*/releases/*/approve",
                        "/projects/*/releases/*/refuse",
                        "/projects/*/releases/*/drafts",
                        "/projects/*/releases/*/drafts/*/take",
                        "/projects/*/releases/*/deployments",
                        "/deployments")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.POST, "/projects/*/releases/*/tags").hasAuthority(operator)
                .requestMatchers(HttpMethod.PATCH, "/projects/*/releases/*").hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.DELETE, "/projects/*/releases/*/statements/*")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.GET, "/people").hasAuthority(operator)
                .requestMatchers("/project-drafts/*").hasAuthority(operator)
                // Drafts of workflows: operators edit them, and auditors read them and their checks.
                .requestMatchers(HttpMethod.GET, "/workflow-drafts", "/workflow-drafts/*", "/workflow-drafts/*/check")
                .hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.PUT, "/workflow-drafts/*").hasAuthority(operator)
                .requestMatchers(HttpMethod.DELETE, "/workflow-drafts/*").hasAuthority(operator)
                // Who also needs the approver role security is up to project workflow, which knows the difference.
                .requestMatchers(HttpMethod.POST, "/workflow-drafts/*/publish").hasAuthority(operator)
                .requestMatchers(HttpMethod.GET, "/workflow-versions", "/workflow-versions/*/*")
                .hasAnyAuthority(operator, auditor)
                .requestMatchers(HttpMethod.POST, "/workflow-versions/*/*/retire").hasAuthority(operator)
                // Only those with the approver role security, which governance asks for.
                .requestMatchers(HttpMethod.POST, "/policy-activations").hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.POST, "/runs/*/replays", "/runs/*/stop").hasAuthority(operator)
                // Content of conversations: operators and auditors only.
                .requestMatchers(
                        HttpMethod.GET, "/runs", "/runs/*/transcript", "/runs/*/trace", "/runs/*/steps/*/*",
                        "/runs/*/budget", "/runs/*/trace/export")
                .hasAnyAuthority(operator, auditor)
                // Where a change came from, what its agents were given, and who did what: operators and auditors only.
                .requestMatchers(
                        HttpMethod.GET,
                        "/work-items/*/provenance",
                        "/work-items/*/context-packs",
                        "/commits/*/provenance",
                        "/audit-entries")
                .hasAnyAuthority(operator, auditor)
                .requestMatchers(
                        HttpMethod.POST,
                        "/work-items/*/answer",
                        "/work-items/*/retry",
                        "/work-items/*/cancel",
                        "/work-items/*/pause",
                        "/work-items/*/resume",
                        "/work-items/*/preview",
                        // Who may accept a finding is up to quality, which asks for the approver roles.
                        "/work-items/*/accepted-findings")
                .hasAnyAuthority(requester, operator)
                // Who may decide which gate is up to governance, which asks for the approver roles.
                .requestMatchers(HttpMethod.POST, "/gates/*/approve", "/gates/*/request-changes")
                .hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.PUT, "/work-items/*/budget").hasAuthority(operator)
                .requestMatchers(HttpMethod.DELETE, "/work-items/*/preview").hasAnyAuthority(requester, operator)
                .requestMatchers(HttpMethod.POST, "/work-items/*/preview/visits")
                .hasAnyAuthority(requester, operator, auditor)
                .requestMatchers(HttpMethod.GET, "/events/failed").hasAuthority(operator)
                .requestMatchers(HttpMethod.POST, "/events/*/replay").hasAuthority(operator)
                .requestMatchers(HttpMethod.GET, "/transitions/failed").hasAuthority(operator)
                .requestMatchers(HttpMethod.POST, "/transitions/*/retry").hasAuthority(operator);
    }

    @Bean
    ApplicationRunner warnIfExposed(ServerProperties server) {
        return _ -> Exposure.check(server.getAddress(), Ssl.isEnabled(server.getSsl()));
    }
}
