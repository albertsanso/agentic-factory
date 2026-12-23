package dev.asf.controlplane;

import dev.asf.governance.core.PathRulesEngine;
import dev.asf.governance.core.PolicyComparer;
import dev.asf.governance.core.PolicyDetails;
import dev.asf.governance.core.PolicyVersions;
import dev.asf.governance.core.RiskAssessor;
import dev.asf.governance.core.application.findpolicies.FindPoliciesQuery;
import dev.asf.governance.core.application.findpolicy.FindPolicyQuery;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.port.PolicyEngine;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The policy versions of the files, and what evaluates them. With a wrong or missing one the process does not start. */
@Configuration
class PolicyConfiguration {

    /** What the folders hold; {@code source} is their directory. */
    record PolicyDeclarations(List<Policy> policies, String source) {}

    /** Both are taken as text: Spring would read a relative {@code Path} as a resource of the web application. */
    @Bean
    PolicyDeclarations policyDeclarations(
            @Value("${asf.policies-dir}") String directory, @Value("${asf.risk-file:}") String riskFile)
            throws IOException {
        var policies = Path.of(directory);
        var source = policies.toAbsolutePath().toString();
        if (!riskFile.isBlank()) {
            throw new IllegalStateException(("ASF_RISK_FILE (asf.risk-file) is set to %s, but risk rules belong to a "
                            + "policy version now: move them to a folder of %s, such as 1.0.0, as policy.yaml with "
                            + "'approvals' and as tests.yaml with examples, and remove the setting")
                    .formatted(riskFile, source));
        }
        return new PolicyDeclarations(PolicyFiles.read(policies), source);
    }

    @Bean
    PolicyEngine policyEngine() {
        return new PathRulesEngine();
    }

    @Bean
    RiskAssessor riskAssessor(PolicyEngine engine) {
        return new RiskAssessor(engine);
    }

    @Bean
    PolicyComparer policyComparer(PolicyEngine engine, RiskAssessor assessor) {
        return new PolicyComparer(engine, assessor);
    }

    /** No reason not to start: a change that needs the role waits until somebody has it. */
    @Bean
    ApplicationRunner warnAboutPolicyRolesNobodyHas(QueryBus queries, ApiUsers users) {
        return _ -> {
            DomainQueryResponse<PolicyVersions> versions = queries.push(new FindPoliciesQuery());
            DomainQueryResponse<PolicyDetails> active = queries.push(
                    new FindPolicyQuery(versions.getResponse().active().toString()));
            rolesNobodyHas(active.getResponse().policy(), users.approverRoles())
                    .forEach(LoggerFactory.getLogger(PolicyConfiguration.class)::warn);
        };
    }

    static List<String> rolesNobodyHas(Policy policy, Set<String> held) {
        var required = policy.approvals().keySet().stream()
                .sorted()
                .filter(role -> !held.contains(role))
                .map(role -> "No user has the approver role '%s' that the active policy %s requires from tier %d on; a "
                                .formatted(role, policy.version(), policy.approvals().get(role).level())
                        + "change that needs it waits until one has");
        var security = held.contains("security")
                ? Stream.<String>of()
                : Stream.of("No user has the approver role 'security', so nobody can activate another policy version "
                        + "than " + policy.version());
        return Stream.concat(required, security).toList();
    }
}
