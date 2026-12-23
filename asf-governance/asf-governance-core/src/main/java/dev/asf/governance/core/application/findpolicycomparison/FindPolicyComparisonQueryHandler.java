package dev.asf.governance.core.application.findpolicycomparison;

import dev.asf.governance.core.PolicyComparer;
import dev.asf.governance.core.PolicyComparison;
import dev.asf.governance.core.PublishedPolicies;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.governance.core.domain.port.RiskAssessmentRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPolicyComparisonQueryHandler
        extends DomainQueryHandler<FindPolicyComparisonQuery, PolicyComparison> {

    /** Enough to show what a version does to the work of a team, and quick to evaluate. */
    private static final int WORK_ITEMS = 500;

    private final PolicyRepository policies;
    private final RiskAssessmentRepository assessments;
    private final PolicyComparer comparer;

    public FindPolicyComparisonQueryHandler(
            PolicyRepository policies, RiskAssessmentRepository assessments, PolicyComparer comparer) {
        this.policies = policies;
        this.assessments = assessments;
        this.comparer = comparer;
    }

    @Override
    public DomainQueryResponse<PolicyComparison> handle(FindPolicyComparisonQuery query) {
        var other = PublishedPolicies.find(policies, query.version());
        if (other.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var active = policies.active()
                .orElseThrow(() -> new IllegalStateException("No policy version is active"));
        return DomainQueryResponse.sucessResponse(comparer.compare(
                active.policy(), other.get().policy(), assessments.mostRecent(WORK_ITEMS)));
    }
}
