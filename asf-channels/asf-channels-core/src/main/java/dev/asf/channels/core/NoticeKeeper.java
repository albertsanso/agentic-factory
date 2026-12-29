package dev.asf.channels.core;

import dev.asf.channels.core.domain.model.Contact;
import dev.asf.channels.core.domain.model.Message;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.MessageKind;
import dev.asf.channels.core.domain.model.MessageState;
import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.port.Chat;
import dev.asf.channels.core.domain.port.ChatMeter;
import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.governance.api.GateDecisions;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Brings the messages of one notice in line with what is true now: sends what is missing, changes what is over and
 * reminds. It asks each time, so no event is needed for a gate that is withdrawn, an approver who is replaced or a gate
 * that was decided while the chat system was away.
 */
public class NoticeKeeper {

    /** A budget that is used up blocks the work within this time, or not at all. */
    static final Duration BLOCK_WITHIN = Duration.ofMinutes(10);
    /** After this time a result is old news. */
    static final Duration RESULT_WITHIN = Duration.ofHours(24);

    /** The requester of work that the factory started itself. */
    private static final String OF_THE_FACTORY = "factory";
    private static final Duration FIRST_RETRY = Duration.ofSeconds(5);
    private static final Duration LONGEST_RETRY = Duration.ofMinutes(5);
    private static final Logger log = LoggerFactory.getLogger(NoticeKeeper.class);

    private final NoticeRepository notices;
    private final Chat chat;
    private final ChatMeter meter;
    private final Contacts contacts;
    private final GateDecisions gates;
    private final WorkItemApi workItems;
    private final Projects projects;
    private final NoticeText text;
    private final Duration reminder;
    private final Clock clock;

    public NoticeKeeper(
            NoticeRepository notices,
            Chat chat,
            ChatMeter meter,
            Contacts contacts,
            GateDecisions gates,
            WorkItemApi workItems,
            Projects projects,
            NoticeText text,
            Duration reminder,
            Clock clock) {
        this.notices = notices;
        this.chat = chat;
        this.meter = meter;
        this.contacts = contacts;
        this.gates = gates;
        this.workItems = workItems;
        this.projects = projects;
        this.text = text;
        this.reminder = reminder;
        this.clock = clock;
    }

    /** What is true now about a notice. {@code gate} and {@code deciders} are those of a gate. */
    private record Now(
            WorkItemView work,
            Map<String, Contact> contacts,
            GateDecisions.Gate gate,
            Set<String> deciders) {}

    public void advance(UUID noticeId) {
        var notice = notices.find(noticeId).orElse(null);
        if (notice == null || notice.settled()) {
            return;
        }
        var work = workItems.find(notice.workItemId()).orElse(null);
        if (work == null) {
            // A trial or a replay: the business of whoever started it.
            notices.update(noticeId, changed -> {
                changed.messages().forEach(message -> changed.drop(message.user(), message.kind()));
                changed.end();
                changed.settle();
            });
            return;
        }
        var now = read(notice, work);
        notices.update(noticeId, changed -> plan(changed, now, clock.instant()));
        var planned = notices.find(noticeId).orElseThrow();
        for (var message : planned.messages()) {
            bringInLine(planned, message, now);
        }
        notices.update(noticeId, changed -> {
            if (changed.ended() && changed.messages().stream().allMatch(message -> isDone(changed, message, now))) {
                changed.settle();
            }
        });
    }

    private Now read(Notice notice, WorkItemView work) {
        var byUser = contacts.all().stream().collect(Collectors.toMap(Contact::user, Function.identity()));
        GateDecisions.Gate gate = null;
        Set<String> deciders = Set.of();
        if (notice.kind() == NoticeKind.GATE) {
            gate = gates.find(notice.gateId()).orElse(null);
            if (gate != null && gate.status() == GateDecisions.Status.OPEN) {
                deciders = gates.deciders(notice.gateId(), byUser.keySet()).keySet();
            }
        }
        return new Now(work, byUser, gate, deciders);
    }

    private void plan(Notice notice, Now now, Instant instant) {
        if (notice.ended()) {
            return;
        }
        var work = now.work();
        switch (notice.kind()) {
            case GATE -> {
                if (now.gate() == null || now.gate().status() != GateDecisions.Status.OPEN) {
                    end(notice);
                } else {
                    planGate(notice, now, instant);
                }
            }
            case BLOCKED -> {
                if (work.status() != WorkItemStatus.BLOCKED) {
                    end(notice);
                } else if (OF_THE_FACTORY.equals(work.requester())) {
                    // Nobody asked for it: the operators are the ones to look.
                    planForOperators(notice, now, MessageKind.FIRST, instant);
                } else if (mayBeTold(work.requester(), now)) {
                    notice.plan(work.requester(), MessageKind.FIRST, instant);
                }
            }
            case BUDGET -> {
                var blocked = work.status() == WorkItemStatus.BLOCKED;
                if (blocked) {
                    notice.sawBlocked();
                }
                var over = work.status() == WorkItemStatus.DONE || work.status() == WorkItemStatus.CANCELLED
                        || !blocked && (notice.seenBlocked()
                                || instant.isAfter(notice.createdAt().plus(BLOCK_WITHIN)));
                if (over) {
                    end(notice);
                } else {
                    planForOperators(notice, now, MessageKind.FIRST, instant);
                }
            }
            case RESULT -> {
                if (mayBeTold(work.requester(), now)) {
                    notice.plan(work.requester(), MessageKind.FIRST, instant);
                }
                // There is one result, and it is told once.
                notice.end();
            }
            case BROKEN_BRANCH -> {
                var authors = now.contacts().values().stream()
                        .filter(contact -> contact.github() != null && contact.github().equalsIgnoreCase(notice.author()))
                        .map(Contact::user)
                        .filter(user -> mayBeTold(user, now))
                        .toList();
                if (authors.isEmpty()) {
                    planForOperators(notice, now, MessageKind.FIRST, instant);
                } else {
                    authors.forEach(user -> notice.plan(user, MessageKind.FIRST, instant));
                }
                notice.end();
            }
        }
    }

    /** What was never sent about something that is over is not sent. */
    private static void end(Notice notice) {
        notice.messages().forEach(message -> notice.drop(message.user(), message.kind()));
        notice.end();
    }

    private void planGate(Notice notice, Now now, Instant instant) {
        now.deciders().forEach(user -> notice.plan(user, MessageKind.FIRST, instant));
        var reachable = now.deciders().stream().anyMatch(user -> notice.message(user, MessageKind.FIRST)
                .map(message -> message.state() != MessageState.FAILED)
                .orElse(false));
        if (!reachable) {
            planForOperators(notice, now, MessageKind.OPERATORS, instant);
        }
        var opened = now.gate().openedAt();
        if (notice.remindedAt() == null && !instant.isBefore(opened.plus(reminder))) {
            // Whoever got the first message only after the time was up needs no reminder of it.
            now.deciders().stream()
                    .filter(user -> notice.message(user, MessageKind.FIRST)
                            .filter(message -> message.sentAt() != null
                                    && message.sentAt().isBefore(opened.plus(reminder)))
                            .isPresent())
                    .forEach(user -> notice.plan(user, MessageKind.REMINDER, instant));
            notice.remind(instant);
        }
        if (notice.escalatedAt() == null && !instant.isBefore(opened.plus(reminder.multipliedBy(2)))) {
            planForOperators(notice, now, MessageKind.OPERATORS, instant);
            notice.escalate(instant);
        }
    }

    private void planForOperators(Notice notice, Now now, MessageKind kind, Instant instant) {
        now.contacts().values().stream()
                .filter(Contact::operator)
                .map(Contact::user)
                .sorted()
                .filter(user -> mayBeTold(user, now))
                .forEach(user -> notice.plan(user, kind, instant));
    }

    private boolean mayBeTold(String user, Now now) {
        return now.contacts().containsKey(user) && hasAccess(user, now);
    }

    private boolean hasAccess(String user, Now now) {
        return projects.accessOf(user).allows(now.work().project());
    }

    /** What the message of this person should say now; null if it is not to be sent. */
    private MessageContent content(Notice notice, Message message, Now now) {
        var sent = message.state() == MessageState.SENT;
        if (!hasAccess(message.user(), now)) {
            return sent ? NoticeText.nothing() : null;
        }
        var work = now.work();
        return switch (notice.kind()) {
            case GATE -> gateContent(message, now, sent);
            case BLOCKED -> notice.ended() ? (sent ? text.goesOn(work) : null) : text.blocked(work);
            case BUDGET -> notice.ended() ? (sent ? text.goesOn(work) : null) : text.budgetUsedUp(work, notice.budget());
            case RESULT -> text.result(work, notice.result(), notice.pullRequestUrl());
            case BROKEN_BRANCH -> text.brokenBranch(work, notice.commit(), notice.pullRequestUrl());
        };
    }

    private MessageContent gateContent(Message message, Now now, boolean sent) {
        var gate = now.gate();
        if (gate == null) {
            return sent ? text.noLongerNeedsYou(now.work()) : null;
        }
        if (gate.status() != GateDecisions.Status.OPEN) {
            return sent ? text.decided(now.work(), gate) : null;
        }
        if (now.deciders().contains(message.user())) {
            return text.asking(now.work(), gate, message.kind());
        }
        if (message.kind() == MessageKind.OPERATORS) {
            return text.waiting(now.work(), gate);
        }
        return sent ? text.noLongerNeedsYou(now.work()) : null;
    }

    private void bringInLine(Notice notice, Message message, Now now) {
        var instant = clock.instant();
        if (message.state() == MessageState.FAILED
                || message.state() == MessageState.SENT && notice.toldOnce()) {
            return;
        }
        var id = notice.id();
        var user = message.user();
        var kind = message.kind();
        var contact = now.contacts().get(user);
        var content = content(notice, message, now);
        if (message.state() == MessageState.PENDING) {
            if (content == null || contact == null) {
                notices.update(id, changed -> changed.drop(user, kind));
                return;
            }
            if (notice.toldOnce() && instant.isAfter(message.createdAt().plus(RESULT_WITHIN))) {
                log.warn("Gave up telling {} the result of work item {}", user, notice.workItemId().value());
                notices.update(id, changed -> changed.failed(user, kind));
                meter.failed(notice.kind());
                return;
            }
        }
        if (!message.due(instant) || content.fingerprint().equals(message.shown())) {
            return;
        }
        try {
            if (message.state() == MessageState.PENDING) {
                var ref = chat.post(contact.account(), content);
                notices.update(id, changed -> changed.sent(user, kind, ref, content.fingerprint(), clock.instant()));
                meter.sent(notice.kind());
            } else {
                chat.update(message.ref(), content);
                notices.update(id, changed -> changed.updated(user, kind, content.fingerprint()));
            }
        } catch (ChatFailure e) {
            if (!e.permanent()) {
                var next = instant.plus(e.retryAfter() != null ? e.retryAfter() : delay(message.attempts()));
                notices.update(id, changed -> changed.retryLater(user, kind, next));
                log.debug("A message to {} waits: {}", user, e.getMessage());
                return;
            }
            log.warn("The chat system refused a message to {}: {}", user, e.getMessage());
            if (message.state() == MessageState.PENDING) {
                notices.update(id, changed -> changed.failed(user, kind));
                meter.failed(notice.kind());
            } else {
                // It stays as it is. Its buttons lead to a refusal, which is safe.
                notices.update(id, changed -> changed.updated(user, kind, content.fingerprint()));
            }
        }
    }

    private boolean isDone(Notice notice, Message message, Now now) {
        return switch (message.state()) {
            case PENDING -> false;
            case FAILED -> true;
            case SENT -> notice.toldOnce()
                    || content(notice, message, now).fingerprint().equals(message.shown());
        };
    }

    private static Duration delay(int attempts) {
        var delay = FIRST_RETRY.multipliedBy(1L << Math.min(attempts, 10));
        return delay.compareTo(LONGEST_RETRY) > 0 ? LONGEST_RETRY : delay;
    }
}
