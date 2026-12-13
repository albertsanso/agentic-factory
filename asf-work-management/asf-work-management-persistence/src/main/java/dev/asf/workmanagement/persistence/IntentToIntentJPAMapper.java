package dev.asf.workmanagement.persistence;

import dev.asf.workmanagement.core.model.Intent;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class IntentToIntentJPAMapper implements Function<Intent, IntentJPA> {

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
        return jpa;
    }
}
