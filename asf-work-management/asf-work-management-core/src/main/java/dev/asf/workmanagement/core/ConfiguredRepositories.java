package dev.asf.workmanagement.core;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import java.util.List;

/** The configured repositories, as a campaign sees them. */
public class ConfiguredRepositories {

    private final SandboxApi sandboxes;
    private final ChangeDeliveryApi delivery;

    public ConfiguredRepositories(SandboxApi sandboxes, ChangeDeliveryApi delivery) {
        this.sandboxes = sandboxes;
        this.delivery = delivery;
    }

    /** By name; refused if the execution service cannot be asked. */
    public List<CampaignMember> all() {
        try {
            return sandboxes.repositories().stream()
                    .sorted()
                    .map(name -> CampaignMember.of(name, delivery.delivers(name)))
                    .toList();
        } catch (SandboxException e) {
            throw CampaignRefusedException.unavailable("The repositories cannot be listed at the moment");
        }
    }
}
