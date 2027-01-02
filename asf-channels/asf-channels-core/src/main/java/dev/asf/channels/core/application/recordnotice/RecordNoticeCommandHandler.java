package dev.asf.channels.core.application.recordnotice;

import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.workmanagement.api.WorkItemApi;
import java.time.Clock;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordNoticeCommandHandler extends DomainCommandHandler<RecordNoticeCommand> {

    private final NoticeRepository notices;
    private final WorkItemApi workItems;
    private final Clock clock;

    public RecordNoticeCommandHandler(NoticeRepository notices, WorkItemApi workItems, Clock clock) {
        this.notices = notices;
        this.workItems = workItems;
        this.clock = clock;
    }

    @Override
    public DomainCommandResponse handle(RecordNoticeCommand command) {
        var own = command.actor() != null
                && workItems.find(command.workItemId())
                        .filter(work -> work.requester().equals(command.actor()))
                        .isPresent();
        if (!own) {
            var now = clock.instant();
            var workItem = command.workItemId();
            var notice = switch (command.kind()) {
                case GATE -> Notice.gate(workItem, command.gateId(), now);
                case BLOCKED -> Notice.blocked(workItem, now);
                case BUDGET -> Notice.budget(workItem, command.budget(), now);
                case RESULT -> Notice.result(workItem, command.result(), command.pullRequestUrl(), now);
                case RELEASE -> Notice.release(command.project(), command.number(), now);
                case REGRESSION -> Notice.regression(command.checkId(), now);
                case ACTION -> Notice.action(command.checkId(), now);
                case BROKEN_BRANCH -> Notice.brokenBranch(
                        workItem, command.commit(), command.author(), command.pullRequestUrl(), now);
            };
            notices.record(notice, command.eventId());
        }
        return DomainCommandResponse.successResponse(command.eventId());
    }
}
