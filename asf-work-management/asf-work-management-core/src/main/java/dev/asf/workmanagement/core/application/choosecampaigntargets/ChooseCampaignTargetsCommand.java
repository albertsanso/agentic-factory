package dev.asf.workmanagement.core.application.choosecampaigntargets;

import java.time.ZonedDateTime;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The repositories of a campaign, and among them its pilot. */
public class ChooseCampaignTargetsCommand extends DomainCommand {

    private final UUID campaign;
    private final long revision;
    private final Set<String> targets;
    private final Set<String> pilot;

    public ChooseCampaignTargetsCommand(UUID campaign, long revision, Set<String> targets, Set<String> pilot) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.campaign = campaign;
        this.revision = revision;
        this.targets = targets;
        this.pilot = pilot;
    }

    public UUID campaign() {
        return campaign;
    }

    public long revision() {
        return revision;
    }

    public Set<String> targets() {
        return targets;
    }

    public Set<String> pilot() {
        return pilot;
    }
}
