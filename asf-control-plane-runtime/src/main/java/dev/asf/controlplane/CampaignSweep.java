package dev.asf.controlplane;

import dev.asf.workmanagement.core.application.advancecampaigns.AdvanceCampaignsCommand;
import org.albertsanso.commons.command.CommandBus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Moves campaigns on. Several control planes can run it: the handler holds the lock of campaigns, and creating the work
 * of a repository twice finds it there.
 */
@Component
class CampaignSweep {

    private final CommandBus commands;

    CampaignSweep(CommandBus commands) {
        this.commands = commands;
    }

    @Scheduled(fixedDelayString = "${asf.campaigns.interval}")
    void sweep() {
        commands.push(new AdvanceCampaignsCommand());
    }
}
