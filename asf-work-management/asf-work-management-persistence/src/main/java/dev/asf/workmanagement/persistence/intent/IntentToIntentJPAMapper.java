package dev.asf.workmanagement.persistence.intent;

import dev.asf.workmanagement.core.domain.model.Intent;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
public class IntentToIntentJPAMapper implements Function<Intent, IntentJPA> {

    @Override
    public IntentJPA apply(Intent intent) {
        if (intent == null) {
            return null;
        }
        var jpa = new IntentJPA();
        jpa.id = intent.id();
        jpa.channel = intent.channel();
        jpa.requester = intent.requester();
        jpa.repository = intent.repository();
        jpa.text = intent.text();
        jpa.receivedAt = intent.receivedAt();
        jpa.urgentReason = intent.urgentReason();
        if (intent.issue() != null) {
            jpa.issueUrl = intent.issue().url();
            jpa.issueNumber = intent.issue().number();
            jpa.issueAccount = intent.issue().account();
            jpa.issueLabelledAt = intent.issue().labelledAt();
            jpa.issueText = intent.issueText();
        }
        return jpa;
    }
}
