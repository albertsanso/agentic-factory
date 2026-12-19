package dev.asf.agentexecution.persistence.agentpin;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.util.UUID;

@Embeddable
record AgentPinKey(@Column(name = "work_item_id") UUID workItemId, @Column(name = "role") String role)
        implements Serializable {}
