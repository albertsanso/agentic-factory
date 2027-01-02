package dev.asf.channels.core;

import dev.asf.changedelivery.api.ReleaseSignOffs;
import dev.asf.channels.core.domain.model.ChatRef;
import dev.asf.channels.core.domain.model.Contact;
import dev.asf.channels.core.domain.model.MessageContent;
import dev.asf.channels.core.domain.model.Notice;
import dev.asf.channels.core.domain.model.NoticeKind;
import dev.asf.channels.core.domain.port.Chat;
import dev.asf.channels.core.domain.port.ChatMeter;
import dev.asf.channels.core.domain.port.Contacts;
import dev.asf.channels.core.domain.port.NoticeRepository;
import dev.asf.operations.api.DeploymentRegressions;
import dev.asf.governance.api.GateDecisions;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.projectworkflow.api.ProjectAccess;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/** The factory and the chat system around the keeper, in memory and on a clock that the test moves. */
class World {

    static final Duration REMINDER = Duration.ofHours(24);
    static final WorkItemId WORK = new WorkItemId(new UUID(1, 1));
    static final UUID GATE = new UUID(2, 1);

    Instant now = Instant.parse("2026-03-02T10:00:00Z");
    final Clock clock = new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    };

    // ------------------------------------------------------------------------------------------ people

    final Map<String, Contact> contacts = new LinkedHashMap<>();
    /** Who has no access to the project of the work. */
    final Set<String> withoutAccess = new LinkedHashSet<>();

    World() {
        person("ann", false);
        person("cora", false);
        person("sam", false);
        person("olga", true);
    }

    void person(String name, boolean operator) {
        contacts.put(name, new Contact(name, "U-" + name, operator));
    }

    // ------------------------------------------------------------------------------------------ the work

    WorkItemStatus status = WorkItemStatus.AWAITING_APPROVAL;
    String description = "Add a rate limit\nwith details that stay here";
    String blockedReason;
    String requester = "ann";
    WorkItemView.Requirement requirement;
    boolean workExists = true;

    WorkItemView work() {
        return new WorkItemView(
                WORK, "shop", "default", description, status, "implement", blockedReason, List.of(), 0,
                new WorkflowRef("simple", "2.0.0"), requester, false, false, requirement);
    }

    final WorkItemApi workItems = (WorkItemApi) Proxy.newProxyInstance(
            WorkItemApi.class.getClassLoader(), new Class<?>[] {WorkItemApi.class}, (_, method, _) -> {
                if (method.getName().equals("find")) {
                    return workExists ? Optional.of(work()) : Optional.empty();
                }
                throw new UnsupportedOperationException(method.getName());
            });

    final Projects projects = (Projects) Proxy.newProxyInstance(
            Projects.class.getClassLoader(), new Class<?>[] {Projects.class}, (_, method, arguments) -> {
                if (method.getName().equals("accessOf")) {
                    return new ProjectAccess(
                            false, withoutAccess.contains((String) arguments[0]) ? Set.of() : Set.of("default"));
                }
                throw new UnsupportedOperationException(method.getName());
            });

    // ------------------------------------------------------------------------------------------ the gate

    GateDecisions.Status gateStatus = GateDecisions.Status.OPEN;
    GateDecisions.Subject subject = GateDecisions.Subject.CHANGE;
    final Set<String> deciders = new LinkedHashSet<>(List.of("cora", "sam"));
    final List<GateDecisions.Decision> decisions = new ArrayList<>();
    boolean needsSignature;
    String action;
    final Instant openedAt = now;
    final List<String> recorded = new ArrayList<>();

    final GateDecisions gates = new GateDecisions() {
        @Override
        public Optional<Gate> find(UUID gateId) {
            return Optional.of(new Gate(
                    gateId, WORK, "implement", subject, new RiskTier(2), "digest", openedAt, gateStatus, decisions, 2, needsSignature, action));
        }

        @Override
        public Map<String, Set<String>> deciders(UUID gateId, Collection<String> users) {
            return users.stream()
                    .filter(user -> gateStatus == Status.OPEN && deciders.contains(user) && !withoutAccess.contains(user))
                    .collect(Collectors.toMap(user -> user, _ -> Set.of("code-owner")));
        }

        @Override
        public Outcome approve(UUID gateId, String approver, String role, String change) {
            recorded.add("approve " + approver + " " + role + " " + change);
            return gateStatus == Status.OPEN ? Outcome.RECORDED : new Outcome("closed");
        }

        @Override
        public Outcome requestChanges(UUID gateId, String approver, String role, String change, String comment) {
            recorded.add("changes " + approver + " " + comment);
            return Outcome.RECORDED;
        }
    };

    // ------------------------------------------------------------------------------------------ the release

    boolean releaseWaits = true;
    boolean releaseNeedsSignature = true;
    final Set<String> releaseDeciders = new LinkedHashSet<>(List.of("cora", "sam"));

    final ReleaseSignOffs releases = (project, number, users) -> Optional.of(new ReleaseSignOffs.SignOff(
            "1.2.0", releaseWaits, releaseNeedsSignature, releaseWaits ? openedAt : null,
            users.stream()
                    .filter(user -> releaseWaits && releaseDeciders.contains(user))
                    .collect(Collectors.toSet())));

    // ------------------------------------------------------------------------------------------ the regression

    final Set<String> onCall = new LinkedHashSet<>();

    final DeploymentRegressions regressions = (check, users) -> Optional.of(new DeploymentRegressions.Regression(
            "shop", "default", "a".repeat(40), openedAt, List.of("errors: 1.0 before, 2.0 after"),
            users.stream().filter(onCall::contains).collect(Collectors.toSet())));

    // ------------------------------------------------------------------------------------------ the chat

    /** What each account got, and what its message says now: keyed by the ID of the message. */
    final Map<String, MessageContent> messages = new LinkedHashMap<>();
    final Map<String, String> accountOf = new LinkedHashMap<>();
    ChatFailure failure;
    int calls;

    final Chat chat = new Chat() {
        @Override
        public ChatRef post(String account, MessageContent content) {
            fail();
            var id = "m" + (messages.size() + 1);
            messages.put(id, content);
            accountOf.put(id, account);
            return new ChatRef("D-" + account, id);
        }

        @Override
        public void update(ChatRef message, MessageContent content) {
            fail();
            messages.put(message.id(), content);
        }

        private void fail() {
            calls++;
            if (failure != null) {
                throw failure;
            }
        }
    };

    /** What the messages to this user say now, oldest first. */
    List<MessageContent> to(String user) {
        return messages.entrySet().stream()
                .filter(entry -> accountOf.get(entry.getKey()).equals("U-" + user))
                .map(Map.Entry::getValue)
                .toList();
    }

    List<String> headlines(String user) {
        return to(user).stream().map(MessageContent::headline).toList();
    }

    final List<String> metered = new ArrayList<>();

    final ChatMeter meter = new ChatMeter() {
        @Override
        public void sent(NoticeKind kind) {
            metered.add("sent " + kind);
        }

        @Override
        public void failed(NoticeKind kind) {
            metered.add("failed " + kind);
        }
    };

    // ------------------------------------------------------------------------------------------ the factory

    final Map<UUID, Notice> notices = new LinkedHashMap<>();
    final Set<UUID> events = new LinkedHashSet<>();
    final List<UUID> woken = new ArrayList<>();

    final NoticeRepository repository = new NoticeRepository() {
        @Override
        public void record(Notice notice, UUID eventId) {
            if (!events.add(eventId)) {
                return;
            }
            notices.values().stream()
                    .filter(other -> other.subject().equals(notice.subject()) && (notice.onlyOnce() || !other.ended()))
                    .findFirst()
                    .ifPresentOrElse(other -> other.join(notice), () -> notices.put(notice.id(), notice));
        }

        @Override
        public Optional<Notice> find(UUID id) {
            return Optional.ofNullable(notices.get(id));
        }

        @Override
        public void update(UUID id, Consumer<Notice> change) {
            change.accept(notices.get(id));
        }

        @Override
        public Optional<UUID> claim(Instant instant, Duration lease) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void renew(UUID id, Instant until) {}

        @Override
        public void release(UUID id, Instant next) {}

        @Override
        public void wake(UUID gateId, Instant instant) {
            woken.add(gateId);
        }
    };

    final Contacts directory = new Contacts() {
        @Override
        public List<Contact> all() {
            return List.copyOf(contacts.values());
        }

        @Override
        public Optional<Contact> ofAccount(String account) {
            return contacts.values().stream().filter(c -> c.account().equals(account)).findFirst();
        }
    };

    final NoticeText text = new NoticeText("https://factory.example/");

    final NoticeKeeper keeper = new NoticeKeeper(
            repository, chat, meter, directory, gates, releases, regressions, (incident, users) -> java.util.Optional.empty(), workItems, projects, text,
            REMINDER, clock);

    /** One round of the sweep. */
    void sweep() {
        notices.values().stream()
                .filter(notice -> !notice.settled())
                .map(Notice::id)
                .toList()
                .forEach(keeper::advance);
    }

    void later(Duration duration) {
        now = now.plus(duration);
    }

    void record(Notice notice) {
        repository.record(notice, UUID.randomUUID());
    }

    Notice only() {
        return notices.values().iterator().next();
    }
}
