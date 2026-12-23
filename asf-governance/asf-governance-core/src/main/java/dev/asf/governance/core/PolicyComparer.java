package dev.asf.governance.core;

import dev.asf.governance.core.PolicyComparison.Difference;
import dev.asf.governance.core.PolicyComparison.ExampleDifference;
import dev.asf.governance.core.PolicyComparison.WorkItemDifference;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.governance.core.domain.port.PolicyEngine;
import java.util.ArrayList;
import java.util.List;

/** Judges the same changes by two policies. */
public class PolicyComparer {

    private final PolicyEngine engine;
    private final RiskAssessor assessor;

    public PolicyComparer(PolicyEngine engine, RiskAssessor assessor) {
        this.engine = engine;
        this.assessor = assessor;
    }

    public PolicyComparison compare(Policy active, Policy other, List<RiskAssessment> past) {
        var examples = 0;
        var ofExamples = new ArrayList<ExampleDifference>();
        // The active version compared with itself has its examples once.
        for (var policy : active.equals(other) ? List.of(active) : List.of(active, other)) {
            for (var example : policy.examples()) {
                examples++;
                var change = example.change();
                var difference = Difference.of(engine.decide(active, change), engine.decide(other, change));
                if (difference.exists()) {
                    ofExamples.add(new ExampleDifference(policy.version(), example.name(), difference));
                }
            }
        }
        var raised = 0;
        var ofWorkItems = new ArrayList<WorkItemDifference>();
        for (var assessment : past) {
            var risk = assessment.risk();
            if (risk.raisedByAgent()) {
                raised++;
            }
            var difference = Difference.of(assessor.replay(active, risk), assessor.replay(other, risk));
            if (difference.exists()) {
                ofWorkItems.add(new WorkItemDifference(assessment.workItemId(), risk.raisedByAgent(), difference));
            }
        }
        return new PolicyComparison(
                active.version(), other.version(), examples, past.size(), raised, ofExamples, ofWorkItems);
    }
}
