package dev.asf.channels.core;

import static dev.asf.channels.core.World.GATE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.channels.core.application.decide.DecideCommand;
import dev.asf.channels.core.application.decide.DecideCommandHandler;
import dev.asf.channels.core.application.opendecision.OpenDecisionQuery;
import dev.asf.channels.core.application.opendecision.OpenDecisionQueryHandler;
import dev.asf.channels.core.application.recordnotice.RecordNoticeCommand;
import dev.asf.channels.core.application.recordnotice.RecordNoticeCommandHandler;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class DecisionTest {

    private final World world = new World();

    private DecisionOpening open(String account) {
        var handler = new OpenDecisionQueryHandler(world.directory, world.gates, world.workItems, world.text);
        return (DecisionOpening) handler.handle(new OpenDecisionQuery(account, GATE)).getResponse();
    }

    private org.albertsanso.commons.command.DomainCommandResponse approve(String account) {
        return new DecideCommandHandler(world.directory, world.gates, world.repository, world.clock)
                .handle(new DecideCommand(account, GATE, "digest", "code-owner", true, null));
    }

    @Test
    void showsAnApproverWhatTheDecisionRestsOn() {
        var dialog = (DecisionOpening.Dialog) open("U-cora");

        assertEquals("Add a rate limit", dialog.title());
        assertEquals(2, dialog.tier());
        assertEquals(2, dialog.attention());
        assertEquals(List.of("code-owner"), dialog.roles());
    }

    @Test
    void tellsAnUnknownAccountAndSomebodyWhoCannotDecideNothingAboutTheWork() {
        for (var account : List.of("U-nobody", "U-ann")) {
            var refused = assertInstanceOf(DecisionOpening.Refused.class, open(account));
            assertFalse(refused.message().contains("rate limit"));
        }
    }

    @Test
    void decidesAsTheUserOfTheAccountAndWakesTheSweep() {
        assertTrue(approve("U-cora").isSuccess());

        assertEquals(List.of("approve cora code-owner digest"), world.recorded);
        assertEquals(List.of(GATE), world.woken);
    }

    @Test
    void decidesNothingForAnUnknownAccount() {
        assertFalse(approve("U-nobody").isSuccess());
        assertTrue(world.recorded.isEmpty());
    }

    @Test
    void doesNotTellARequesterAboutTheirOwnCancellation() {
        var handler = new RecordNoticeCommandHandler(world.repository, world.workItems, world.clock);

        handler.handle(RecordNoticeCommand.cancelled(UUID.randomUUID(), World.WORK, "ann"));
        assertTrue(world.notices.isEmpty());

        handler.handle(RecordNoticeCommand.cancelled(UUID.randomUUID(), World.WORK, "olga"));
        assertEquals(1, world.notices.size());
    }
}
