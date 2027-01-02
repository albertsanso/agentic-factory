package dev.asf.issuetracking.core;

import dev.asf.changedelivery.api.ChangeDeliveryApi;
import dev.asf.changedelivery.api.DeliveryStatus;
import dev.asf.changedelivery.api.PullRequestView;
import dev.asf.governance.api.GateDecisions;
import dev.asf.issuetracking.core.application.lookatissues.LookAtIssuesCommand;
import dev.asf.issuetracking.core.application.lookatissues.LookAtIssuesCommandHandler;
import dev.asf.issuetracking.core.application.reportissue.ReportIssueCommand;
import dev.asf.issuetracking.core.application.reportissue.ReportIssueCommandHandler;
import dev.asf.issuetracking.core.application.takeanswers.TakeAnswersCommand;
import dev.asf.issuetracking.core.application.takeanswers.TakeAnswersCommandHandler;
import dev.asf.issuetracking.core.domain.model.TrackedIssue;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.issuetracking.core.domain.model.TrackedStatus;
import dev.asf.issuetracking.core.domain.model.TrackerAccount;
import dev.asf.issuetracking.core.domain.port.IssueTracker;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.IntentIntake;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** A tracker, the storage and the other contexts, in memory, and the use cases over them. */
class World {

    static final TrackedRepository REPOSITORY = new TrackedRepository("demo", "acme/demo", "factory", 2);
    static final TrackerAccount ANN = new TrackerAccount("ann-gh", 1);
    static final TrackerAccount EVE = new TrackerAccount("eve-gh", 2);

    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    final Clock clock = new Clock() {
        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    };

    final Tracker tracker = new Tracker();
    final Storage storage = new Storage();
    final Intake intake = new Intake();
    final Map<WorkItemId, WorkItemView> work = new HashMap<>();
    final Map<WorkItemId, PullRequestView> pullRequests = new HashMap<>();
    final Map<WorkItemId, GateDecisions.Gate> gates = new HashMap<>();
    /** GitHub login to user. */
    final Map<String, String> accounts = new HashMap<>(Map.of("ann-gh", "ann", "eve-gh", "eve"));

    private final WorkItemApi workItems = proxy(WorkItemApi.class, "find", id -> Optional.ofNullable(work.get(id)));
    private final ChangeDeliveryApi delivery =
            proxy(ChangeDeliveryApi.class, "find", id -> Optional.ofNullable(pullRequests.get(id)));
    private final GateDecisions gateDecisions =
            proxy(GateDecisions.class, "openGate", id -> Optional.ofNullable(gates.get(id)));
    final IssueCommentText text = new IssueCommentText(new PortalAddress("https://factory.example/"));

    World() {
        // The first look at the repository: what is labelled from now on counts.
        look();
        advance(Duration.ofMinutes(1));
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, String name, java.util.function.Function<WorkItemId, Object> answer) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, arguments) -> {
            if (method.getName().equals(name)) {
                return answer.apply((WorkItemId) arguments[0]);
            }
            throw new UnsupportedOperationException(method.getName());
        });
    }

    void advance(Duration time) {
        now = now.plus(time);
    }

    IssueRound look() {
        return (IssueRound) new LookAtIssuesCommandHandler(
                        tracker, storage, login -> Optional.ofNullable(accounts.get(login)), intake, workItems, clock)
                .handle(new LookAtIssuesCommand(REPOSITORY))
                .getResponse();
    }

    void takeAnswers() {
        new TakeAnswersCommandHandler(
                        tracker, storage, login -> Optional.ofNullable(accounts.get(login)), intake, workItems)
                .handle(new TakeAnswersCommand(REPOSITORY));
    }

    /** Returns the number of comments that failed. */
    int report() {
        var handler = new ReportIssueCommandHandler(
                tracker, storage, workItems, gateDecisions, delivery, text, clock);
        var failed = 0;
        for (var issue : storage.findUnfinished()) {
            failed += (Integer) handler.handle(new ReportIssueCommand(REPOSITORY, issue.label())).getResponse();
        }
        return failed;
    }

    /** The row of an issue, the newest first. */
    TrackedIssue row(int number) {
        return storage.rows.values().stream()
                .filter(row -> row.number() == number)
                .reduce((_, later) -> later)
                .orElseThrow();
    }

    /** The bodies of the comments that the factory made in an issue, without the markers. */
    List<String> own(int number) {
        return tracker.comments(number).stream()
                .filter(IssueTracker.IssueComment::own)
                .map(comment -> comment.body().substring(comment.body().indexOf('\n') + 1))
                .toList();
    }

    void set(WorkItemId id, WorkItemStatus status) {
        set(id, status, null, null);
    }

    void set(WorkItemId id, WorkItemStatus status, String reason, String question) {
        work.put(id, new WorkItemView(
                id, "demo", "default", "Do it", status, "specify", reason, List.of(), 0,
                new WorkflowRef("simple", "2.0.0"), "ann", false, false, null, null, question));
    }

    void openSpecificationGate(WorkItemId id, UUID gate) {
        gates.put(id, new GateDecisions.Gate(
                gate, id, "specify", GateDecisions.Subject.SPECIFICATION, RiskTier.LOWEST, "digest", now,
                GateDecisions.Status.OPEN, List.of(), 0, false, null));
    }

    void pullRequest(WorkItemId id, DeliveryStatus status) {
        pullRequests.put(id, new PullRequestView(
                id, status, 9, "https://github.com/acme/demo/pull/9", "asf/x", "abc", null));
    }

    /** Issues with their labels and comments. */
    class Tracker implements IssueTracker {

        final Map<Integer, Issue> issues = new LinkedHashMap<>();
        private final Map<Integer, List<IssueComment>> comments = new HashMap<>();
        private long nextComment = 100;
        private int labels;
        /** Thrown by every write, until it is null again. */
        RuntimeException failure;

        /** Stops after a comment was posted, before the factory notes it. */
        boolean stopAfterPost;

        int posts;
        int edits;

        /** An issue on which {@code account} sets the label now. */
        void label(int number, TrackerAccount account, String title, String description) {
            issues.put(number, new Issue(
                    number, "https://github.com/acme/demo/issues/" + number, title, description, null,
                    new Label("label-" + ++labels, account, now), true, true));
        }

        void label(int number) {
            label(number, ANN, "Issue " + number, "Please");
        }

        void unlabel(int number) {
            var issue = issues.get(number);
            issues.put(number, new Issue(
                    number, issue.url(), issue.title(), issue.description(), issue.changedAt(), issue.label(),
                    issue.open(), false));
        }

        void edit(int number) {
            var issue = issues.get(number);
            issues.put(number, new Issue(
                    number, issue.url(), issue.title(), "Changed", now, issue.label(), issue.open(), issue.labelled()));
        }

        long comment(int number, TrackerAccount author, String body) {
            return add(number, author, body, false, false);
        }

        long editedComment(int number, TrackerAccount author, String body) {
            return add(number, author, body, true, false);
        }

        private long add(int number, TrackerAccount author, String body, boolean edited, boolean own) {
            var id = nextComment++;
            comments.computeIfAbsent(number, _ -> new ArrayList<>())
                    .add(new IssueComment(id, author, body, edited, own));
            return id;
        }

        List<IssueComment> comments(int number) {
            return comments.getOrDefault(number, List.of());
        }

        @Override
        public List<ListedIssue> labelled(TrackedRepository repository) {
            return issues.values().stream()
                    .filter(issue -> issue.open() && issue.labelled())
                    .map(issue -> new ListedIssue(issue.number(), now))
                    .toList();
        }

        @Override
        public Optional<Issue> read(TrackedRepository repository, ListedIssue issue) {
            return readNow(repository, issue.number());
        }

        @Override
        public Optional<Issue> readNow(TrackedRepository repository, int number) {
            return Optional.ofNullable(issues.get(number));
        }

        /** Issues that are gone. */
        final java.util.Set<Integer> gone = new java.util.HashSet<>();

        @Override
        public List<IssueComment> commentsAfter(TrackedRepository repository, int number, long after) {
            if (gone.contains(number)) {
                throw new TrackerRefused("gone");
            }
            return comments(number).stream().filter(comment -> comment.id() > after).toList();
        }

        @Override
        public long post(TrackedRepository repository, int number, String body) {
            if (failure != null) {
                throw failure;
            }
            posts++;
            var id = add(number, new TrackerAccount("factory[bot]", 99), body, false, true);
            if (stopAfterPost) {
                stopAfterPost = false;
                throw new IllegalStateException("stopped");
            }
            return id;
        }

        @Override
        public void edit(TrackedRepository repository, int number, long comment, String body) {
            if (failure != null) {
                throw failure;
            }
            edits++;
            var list = comments.get(number);
            for (var i = 0; i < list.size(); i++) {
                var old = list.get(i);
                if (old.id() == comment) {
                    list.set(i, new IssueComment(comment, old.author(), body, true, true));
                }
            }
        }

        @Override
        public Optional<Long> findOwn(TrackedRepository repository, int number, String marker) {
            return comments(number).stream()
                    .filter(comment -> comment.own() && comment.body().contains(marker))
                    .map(IssueComment::id)
                    .findFirst();
        }
    }

    /** As the database: one row per label, and one open row per issue. */
    static class Storage implements TrackedIssueRepository {

        final Map<String, TrackedIssue> rows = new LinkedHashMap<>();
        final Map<Look, Instant> looks = new HashMap<>();
        /** Run once before the next change: what another sweep does in the meantime. */
        Runnable meanwhile;

        @Override
        public Optional<TrackedIssue> find(String label) {
            return Optional.ofNullable(rows.get(label));
        }

        @Override
        public Optional<TrackedIssue> findOpen(String repository, int number) {
            return findOpen(repository).stream().filter(row -> row.number() == number).findFirst();
        }

        @Override
        public List<TrackedIssue> findOpen(String repository) {
            return rows.values().stream()
                    .filter(row -> row.repository().equals(repository) && row.isOpen())
                    .toList();
        }

        @Override
        public List<TrackedIssue> findUnfinished() {
            return rows.values().stream().filter(row -> !row.finished()).toList();
        }

        @Override
        public boolean create(TrackedIssue issue) {
            if (rows.containsKey(issue.label())
                    || issue.isOpen() && findOpen(issue.repository(), issue.number()).isPresent()) {
                return false;
            }
            rows.put(issue.label(), issue);
            return true;
        }

        @Override
        public void update(String label, Consumer<TrackedIssue> change) {
            var other = meanwhile;
            meanwhile = null;
            if (other != null) {
                other.run();
            }
            find(label).ifPresent(change);
        }

        @Override
        public Instant firstLook(Look look, Instant now) {
            return looks.computeIfAbsent(look, _ -> now);
        }

        @Override
        public void forgetFirstLooks(Collection<Look> configured) {
            looks.keySet().retainAll(configured);
        }
    }

    /** Accepts the intents of every user but those in {@code refusals}. */
    class Intake implements IntentIntake {

        final Map<String, Refusal> refusals = new HashMap<>();
        final Map<String, IssueIntent> submitted = new LinkedHashMap<>();
        final List<String> answers = new ArrayList<>();
        final List<WorkItemId> similar = new ArrayList<>();
        Answered answered = Answered.TAKEN;

        @Override
        public Submitted submit(IssueIntent intent) {
            var refusal = refusals.get(intent.user());
            if (refusal != null) {
                return new Submitted(null, refusal);
            }
            submitted.put(intent.label(), intent);
            var id = id(intent.label());
            set(id, WorkItemStatus.IN_PROGRESS);
            return new Submitted(id, null);
        }

        WorkItemId id(String label) {
            return new WorkItemId(UUID.nameUUIDFromBytes(label.getBytes()));
        }

        @Override
        public Optional<WorkItemId> started(String label) {
            return submitted.containsKey(label) ? Optional.of(id(label)) : Optional.empty();
        }

        @Override
        public List<WorkItemId> similar(String user, String repository, String text) {
            return similar;
        }

        @Override
        public Answered answer(WorkItemId workItem, String user, String question, String text) {
            answers.add(user + ":" + question + ":" + text);
            return answered;
        }
    }

    TrackedStatus status(int number) {
        return row(number).status();
    }
}
