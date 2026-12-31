package dev.asf.controlplane;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.execution.api.SandboxApi;
import dev.asf.governance.api.ActivePolicy;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.projectworkflow.api.Workflows;
import dev.asf.workmanagement.core.BriefRule;
import dev.asf.workmanagement.core.CampaignReader;
import dev.asf.workmanagement.core.CampaignStates;
import dev.asf.workmanagement.core.ConfiguredRepositories;
import dev.asf.workmanagement.core.domain.port.WorkItemRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.env.Environment;

/** Maintenance campaigns. */
@Configuration
class CampaignConfiguration {

    @Bean
    CampaignSettings campaignSettings(Environment environment) {
        return CampaignSettings.read(environment);
    }

    @Bean
    CampaignStates campaignStates(
            WorkItemRepository workItems,
            @Lazy ChangeDeliveryApi delivery,
            @Lazy Projects projects,
            @Lazy RunCosts costs) {
        return new CampaignStates(workItems, delivery, projects, costs);
    }

    @Bean
    ConfiguredRepositories configuredRepositories(SandboxApi sandboxes, @Lazy ChangeDeliveryApi delivery) {
        return new ConfiguredRepositories(sandboxes, delivery);
    }

    @Bean
    BriefRule briefRule(@Lazy Workflows workflows, @Lazy ActivePolicy policy) {
        return new BriefRule(workflows, policy);
    }

    @Bean
    CampaignReader campaignReader(CampaignStates states, @Lazy Projects projects, BriefRule briefRule) {
        return new CampaignReader(states, projects, briefRule);
    }
}
