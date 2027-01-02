package dev.asf.e2e;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.LocatorAssertions;
import com.microsoft.playwright.impl.driver.Driver;
import com.microsoft.playwright.options.AriaRole;
import dev.asf.e2e.Factory.Service;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/**
 * People use the built portal in a real browser, against the five processes. Only with the profile {@code portal},
 * which {@code scripts/verify.sh portal} sets after it built the portal: this needs Node, Playwright and its browser.
 */
class PortalIT {

    private static final Path ROOT = Path.of(System.getProperty("asf.root")).toAbsolutePath().normalize();

    /** Longer than any stage takes, and than the ten seconds within which a page must show it. */
    private static final double SLOW = 90_000;

    private static FakeClaude claude;
    private static Factory factory;
    private static Playwright playwright;
    private static Browser browser;
    private static String axe;
    private static final AtomicInteger PICTURES = new AtomicInteger();

    @TempDir
    static Path directory;

    /** What any page asked for or complained about, in the order in which it happened. */
    private final List<String> requests = new CopyOnWriteArrayList<>();

    private final List<String> complaints = new CopyOnWriteArrayList<>();

    @BeforeAll
    static void start() throws Exception {
        var portal = ROOT.resolve("portal/dist");
        assertThat(portal.resolve("index.html")).as("the built portal: run scripts/verify.sh portal").exists();
        axe = Files.readString(ROOT.resolve("portal/node_modules/axe-core/axe.min.js"));
        // The browser is installed here, only the one that is used; Playwright would download three of them.
        var environment = Map.of("PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD", "1");
        var install = Driver.ensureDriverInstalled(environment, false).createProcessBuilder();
        install.command().addAll(List.of("install", "--only-shell", "chromium"));
        assertThat(install.inheritIO().start().waitFor()).as("installing the browser").isZero();
        playwright = Playwright.create(new Playwright.CreateOptions().setEnv(environment));
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));

        claude = new FakeClaude();
        factory = new Factory(claude.url(), directory, Factory::writeReadme, "test-key",
                Map.of(Service.CONTROL_PLANE, Map.of(
                        "ASF_PORTAL_DIR", portal.toString(),
                        "ASF_AGENTS_DIR", agentsWithARule().toString(),
                        // One work item is enough for people to decide about a canary.
                        "ASF_CANARY_MIN_WORK_ITEMS", "1",
                        "ASF_CANARY_SWEEP_INTERVAL", "1s",
                        "ASF_CAMPAIGN_INTERVAL", "1s")));
        factory.start();
    }

    /** The shipped agents, of which the Coder may not write below {@code secret}, so that a call can be denied. */
    private static Path agentsWithARule() throws IOException {
        var shipped = ROOT.resolve("config/agents");
        var agents = directory.resolve("agents-with-a-rule");
        try (var files = Files.walk(shipped)) {
            for (var file : files.toList()) {
                var target = agents.resolve(shipped.relativize(file));
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target);
                }
            }
        }
        Files.writeString(
                agents.resolve("coder/1.2.0/agent.yaml"),
                """
                rules:
                  - tool: write_file
                    argument: path
                    deny: ["secret/**"]
                """,
                StandardOpenOption.APPEND);
        return agents;
    }

    @AfterAll
    static void stop() {
        if (playwright != null) {
            playwright.close();
        }
        if (factory != null) {
            factory.close();
        }
        if (claude != null) {
            claude.close();
        }
    }

    /** No page may ask another server for anything, nor try something that its policy forbids. */
    @AfterEach
    void staysAtHome() {
        assertThat(requests).allMatch(request -> request.startsWith(factory.url(Service.CONTROL_PLANE) + "/"));
        assertThat(complaints).noneMatch(complaint -> complaint.contains("Content Security Policy"));
    }

    @Test
    void aPersonSignsInAndOutAndAWrongPasswordOpensNothing() {
        var item = submit("Sign in to read me");
        try (var context = context(1280)) {
            var page = page(context);
            page.navigate("/portal/work-items/" + item);

            var login = factory.loginOf(factory.requesterToken());
            var password = page.getByLabel("Password");
            assertThat(password).isVisible();
            accessible(page);
            page.getByLabel("User name").fill(login.name());
            password.fill("not the password");
            button(page, "Sign in").click();
            assertThat(page.getByText("The user name or the password is wrong.")).isVisible();
            assertThat(context.cookies()).isEmpty();
            assertThat(page.content()).doesNotContain("Sign in to read me");

            password.fill(login.password());
            button(page, "Sign in").click();
            assertThat(heading(page, "Sign in to read me")).isVisible();
            assertThat(page.url()).endsWith("/portal/work-items/" + item);
            assertThat(page.getByText("e2e-requester")).isVisible();

            // What a script in the page could read.
            var kept = (String) page.evaluate(
                    "() => JSON.stringify([document.cookie, {...localStorage}, {...sessionStorage}])");
            assertThat(kept).isEqualTo("[\"\",{},{}]");
            assertThat(context.cookies()).singleElement().satisfies(cookie -> {
                assertThat(cookie.name).isEqualTo("asf_session");
                assertThat(cookie.httpOnly).isTrue();
                assertThat(cookie.value).doesNotContain(login.password()).isNotEqualTo(factory.requesterToken());
            });
            var cookie = context.cookies().getFirst().value;

            button(page, "Sign out").click();
            assertThat(page.getByLabel("Password")).isVisible();
            assertThat(context.cookies()).isEmpty();
            var status = factory.client(Service.CONTROL_PLANE).build().get().uri("/session")
                    .header("Cookie", "asf_session=" + cookie)
                    .exchange((_, response) -> response.getStatusCode().value());
            assertThat(status).isEqualTo(401);
        }
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    @Test
    void aDiagnosisShowsTheFailedCheckAndTheWordsOfTheAgent() throws Exception {
        factory.github().createBranch("acme/pr", "portal-broken");
        var head = factory.github()
                .commit("acme/pr", "portal-broken", "Broken.java", "class Broken {}\n", "someone");
        var number = factory.github()
                .openByPerson("acme/pr", "portal-broken", "Break it", "Please look", "someone", "acme/pr");
        factory.github().checkRun("acme/pr", head, "build", "failure", "1 failed", "expected hello\n");
        var item = factory.api().post().uri("/build-diagnoses")
                .body(Map.of("repository", "pr", "pullRequest", number))
                .retrieve().body(JsonNode.class).path("id").asString();

        try (var context = context(360)) {
            var page = signedIn(context, factory.requesterToken(), "/portal/work-items/" + item);
            var diagnosis = page.getByRole(
                    AriaRole.REGION, new Page.GetByRoleOptions().setName("Diagnosis").setExact(true));
            assertThat(diagnosis).containsText("In the words of the agent", containsSlow());
            assertThat(diagnosis).containsText(head);
            assertThat(diagnosis).containsText("A defect in the code");
            assertThat(page.getByText("Diagnosis of a failed build")).isVisible();
            accessible(page);
            fits(page);
        }
    }

    @Test
    void aRequesterSubmitsWorkAnswersItsQuestionAndSeesItGoOnWithoutAReload() {
        claude.blockedText = "Portal question";
        String item;
        try (var context = context(1280)) {
            var page = signedIn(context, factory.requesterToken(), "/portal/new");
            accessible(page);
            page.getByLabel("Repository").selectOption("demo");
            page.getByLabel("What should change?").fill("Portal question: greet people\n\nAll of them.");
            button(page, "Submit").dblclick();

            assertThat(heading(page, "Portal question: greet people")).isVisible();
            page.evaluate("() => { window.neverReloaded = true; }");
            var blocked = page.getByRole(
                    AriaRole.REGION, new Page.GetByRoleOptions().setName(Pattern.compile("^Blocked")));
            assertThat(blocked).isVisible(slow());
            accessible(page);
            aRepeatedIntentShowsTheOpenOne(context, page.url());
            claude.blockedText = null;
            page.getByLabel("Your answer").fill("In the greeting service");
            button(page, "Answer and continue").click();

            assertThat(blocked).isHidden(hiddenSlow());
            assertThat(page.getByText("In the greeting service")).isVisible();
            var stages = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Stages"));
            assertThat(stages.getByRole(AriaRole.LISTITEM).first()).containsText("done", containsSlow());
            assertThat(page.evaluate("() => window.neverReloaded")).isEqualTo(true);

            // Pressed twice, submitted once.
            page.navigate("/portal/work-items?repository=demo");
            assertThat(page.getByRole(
                            AriaRole.LINK, new Page.GetByRoleOptions().setName("Portal question: greet people")))
                    .hasCount(1);
            accessible(page);
            link(page, "Portal question: greet people").click();
            assertThat(page).hasURL(Pattern.compile("/work-items/[0-9a-f-]{36}$"));
            item = page.url().substring(page.url().lastIndexOf('/') + 1);
        } finally {
            claude.blockedText = null;
        }
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    /** The same words in another order, so that the list tells the two apart. */
    private void aRepeatedIntentShowsTheOpenOne(BrowserContext context, String address) {
        var page = signedIn(context, null, "/portal/new");
        page.getByLabel("Repository").selectOption("demo");
        page.getByLabel("What should change?").fill("Greet people: a question of the portal");
        // The second click must not submit what the first one found similar work for.
        button(page, "Submit").dblclick();
        assertThat(heading(page, "Somebody may have asked for this already")).isFocused();
        assertThat(button(page, "Submit anyway")).isEnabled();
        assertThat(page).hasURL(Pattern.compile("/portal/new$"));
        page.setViewportSize(360, 800);
        fits(page);
        accessible(page);

        var existing = page.waitForPopup(() -> link(page, "Portal question: greet people").click());
        assertThat(existing).hasURL(address);
        assertThat(heading(existing, "Portal question: greet people")).isVisible();
        existing.close();

        button(page, "Submit anyway").click();
        assertThat(heading(page, "Greet people: a question of the portal")).isVisible();
        assertThat(page).hasURL(Pattern.compile("/work-items/[0-9a-f-]{36}$"));
        var item = page.url().substring(page.url().lastIndexOf('/') + 1);
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
        page.close();
    }

    @Test
    void twoPeopleApproveARiskyChangeEachInTheirBrowser() {
        var title = "CI intent: approved by two people";
        var item = submit(title);
        awaitGate(item);
        try (var ownerContext = context(1280); var securityContext = context(1280)) {
            var owner = signedIn(ownerContext, factory.approverToken("code-owner"), "/portal/approvals");
            var security = signedIn(securityContext, factory.approverToken("security"), "/portal/approvals");
            assertThat(link(owner, title)).isVisible();
            assertThat(link(security, title)).isVisible();
            accessible(owner);

            // Without a mouse, from the list to the decision.
            tabTo(owner, link(owner, title));
            owner.keyboard().press("Enter");
            assertThat(heading(owner, title)).isFocused();
            assertThat(owner.getByText("on: push")).isVisible();
            // A font that joins characters would show another change than the one that is approved.
            assertThat(owner.getByText("on: push")).hasCSS("font-variant-ligatures", "none");
            assertThat(owner.getByText("security must approve too")).isVisible();
            accessible(owner);
            tabTo(owner, button(owner, "Approve as code-owner"));
            owner.keyboard().press("Enter");
            assertThat(owner.getByText("You have already approved this gate")).isVisible();

            // The second one is on the list still, and it leaves both lists by itself.
            link(owner.getByRole(AriaRole.NAVIGATION), "Approvals").click();
            assertThat(heading(owner, "Waiting for you")).isVisible();
            assertThat(owner.getByText("Loading…")).isHidden();
            assertThat(link(owner, title)).isHidden();
            assertThat(link(security, title)).isVisible();
            var second = signedIn(securityContext, null, "/portal/approvals");
            link(second, title).click();
            button(second, "Approve as security").click();
            assertThat(second.getByText("The gate is already decided or withdrawn")).isVisible();
            assertThat(link(security, title)).isHidden(hiddenSlow());
        }
        await().atMost(Duration.ofSeconds(60)).until(() -> workItem(item).path("status").asString().equals("DONE"));
    }

    @Test
    void theDashboardLeadsToADecisionAndTheMergedWorkIsBehindTheLeadTime() throws Exception {
        var title = "Pull request intent: from the dashboard";
        var item = factory.api().post().uri("/intents").body(Map.of("repository", "pr", "text", title)).retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
        try (var wide = context(1280); var narrow = context(360)) {
            // After signing in without an address, the dashboard is the first page.
            var page = page(wide);
            page.navigate("/portal/");
            fillIn(page, factory.approverToken("code-owner"));
            assertThat(heading(page, "Dashboard")).isVisible();
            assertThat(page).hasURL(Pattern.compile("/portal/?$"));

            var needs = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Needs you"));
            assertThat(link(needs, "Decide about the change: " + title)).isVisible(slow());
            assertThat(page.getByText("Loading…")).isHidden();
            accessible(page);
            var phone = signedIn(narrow, factory.approverToken("code-owner"), "/portal/");
            assertThat(link(phone, "Decide about the change: " + title)).isVisible();
            assertThat(phone.getByText("Loading…")).isHidden();
            fits(phone);
            accessible(phone);

            tabTo(page, link(needs, "Decide about the change: " + title));
            page.keyboard().press("Enter");
            button(page, "Approve as code-owner").click();
            assertThat(page.getByText("The gate is already decided or withdrawn")).isVisible();
            link(page.getByRole(AriaRole.NAVIGATION), "Dashboard").click();
            assertThat(link(needs, "Decide about the change: " + title)).isHidden(hiddenSlow());

            await().atMost(Duration.ofSeconds(90))
                    .until(() -> workItem(item).path("status").asString().equals("IN_REVIEW"));
            var pull = factory.api().get().uri("/work-items/{id}/pull-request", item).retrieve().body(JsonNode.class);
            factory.github().merge("acme/pr", pull.path("number").asInt());
            await().atMost(Duration.ofSeconds(90)).until(() -> workItem(item).path("status").asString().equals("DONE"));

            // The figures are not polled: they are calculated again on request.
            button(page, "Calculate again").click();
            link(page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Lead time")), "Based on").click();
            assertThat(heading(page, "Lead time")).isFocused();
            assertThat(link(page, title)).isVisible();
            accessible(page);
            phone.navigate("/portal/figures?figure=lead-time");
            assertThat(link(phone, title)).isVisible();
            fits(phone);
            link(page, title).click();
            assertThat(heading(page, title)).isVisible();
        }
    }

    /** With a factory of its own: naming checks and allowing merges would change what the other tests see. */
    @Test
    void aMergeOfTheFactoryIsReviewedInTheBrowserAndAutomaticMergingIsStoppedThere(@TempDir Path own)
            throws Exception {
        var settings = Map.of(
                Service.CONTROL_PLANE, Map.of("ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString()));
        try (var model = new FakeClaude();
                var merging = new Factory(model.url(), own, Factory::writeReadme, "test-key", settings)
                        .automaticMerge()) {
            merging.start();
            merging.client(Service.CONTROL_PLANE)
                    .defaultHeaders(headers -> headers.setBearerAuth(merging.guardToken()))
                    .build()
                    .post()
                    .uri("/projects")
                    .body(Map.of(
                            "key", "merging",
                            "name", "Merging",
                            "riskClass", "low",
                            "workflow", "simple@1.2.0",
                            "repositories", List.of("pr"),
                            "members", List.of("e2e-requester", "e2e-code-owner", "e2e-security"),
                            "approvers",
                            Map.of("code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-security")),
                            "automaticMerge", Map.of("highestTier", 0)))
                    .retrieve()
                    .toBodilessEntity();
            var title = "Merge intent browser: reviewed in the browser";
            var item = merging.api().post().uri("/intents").body(Map.of("repository", "pr", "text", title))
                    .retrieve()
                    .body(JsonNode.class)
                    .path("id")
                    .asString();
            Supplier<String> status = () -> merging.api().get().uri("/work-items/{id}", item).retrieve()
                    .body(JsonNode.class)
                    .path("status")
                    .asString();
            await().atMost(Duration.ofSeconds(150)).until(() -> {
                if (status.get().equals("AWAITING_APPROVAL")) {
                    merging.approve(item);
                }
                return status.get().equals("IN_REVIEW");
            });
            merging.github().checkRun(
                    "acme/pr", merging.github().branch("acme/pr", "asf/" + item), "test", "success", "", null);
            await().atMost(Duration.ofSeconds(90)).until(() -> status.get().equals("DONE"));

            var options = new Browser.NewContextOptions()
                    .setBaseURL(merging.url(Service.CONTROL_PLANE))
                    .setViewportSize(1280, 800);
            try (var owner = browser.newContext(options); var operator = browser.newContext(options)) {
                var page = owner.newPage();
                page.navigate("/portal/");
                signInTo(page, merging.loginOf(merging.approverToken("code-owner")));
                var needs = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Needs you"));
                assertThat(link(needs, "Review a merged change: " + title)).isVisible(slow());
                link(needs, "Review a merged change: " + title).click();
                assertThat(page.getByText("This change is merged already")).isVisible();
                accessible(page);
                button(page, "No defect").click();
                assertThat(page.getByText("No defect, found by")).isVisible();

                var stopping = operator.newPage();
                stopping.navigate("/portal/");
                signInTo(stopping, merging.loginOf(merging.guardToken()));
                button(stopping, "Stop automatic merging").click();
                button(stopping.getByRole(AriaRole.DIALOG), "Stop automatic merging").click();
                assertThat(stopping.getByText("Automatic merging is stopped.")).isVisible();
                accessible(stopping);
                button(stopping, "Lift the stop").click();
                stopping.getByLabel("Reason").fill("Looked into it");
                button(stopping.getByRole(AriaRole.DIALOG), "Lift the stop").click();
                assertThat(stopping.getByText("Automatic merging is stopped.")).isHidden();
            }
        }
    }

    @Test
    void thePersonOnCallApprovesARollbackFromTheIncidentAndSeesItRecover(@TempDir Path own) throws Exception {
        try (var incidents = new Incidents(own, Map.of("ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString()))) {
            var id = incidents.alert();
            var options = new Browser.NewContextOptions()
                    .setBaseURL(incidents.factory.url(Service.CONTROL_PLANE))
                    .setViewportSize(360, 800);
            try (var onCall = browser.newContext(options)) {
                var page = onCall.newPage();
                page.navigate("/portal/incidents");
                signInTo(page, incidents.factory.loginOf(incidents.factory.approverToken("on-call")));
                link(page, "Errors").click();
                var action = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Action on production"));
                assertThat(action.getByText("Deploy the previous version")).isVisible(slow());
                fits(page);
                accessible(page);

                link(action, "Open the approval").click();
                var shown = page.getByRole(
                        AriaRole.REGION, new Page.GetByRoleOptions().setName("The action and the analysis"));
                assertThat(shown.getByText("starts the workflow deploy.yml")).isVisible(slow());
                fits(page);
                accessible(page);
                button(page, "Approve as on-call").click();

                page.navigate("/portal/incidents/" + id);
                assertThat(action.getByText("Recovered", new Locator.GetByTextOptions().setExact(true)))
                        .isVisible(slow());
                accessible(page);
                button(page, "Close the incident").click();
                assertThat(page.getByText("closed by e2e-on-call")).isVisible(slow());
                assertThat(button(page, "Close the incident")).isHidden();
            }
        }
    }

    private static void signInTo(Page page, Factory.Login login) {
        page.getByLabel("User name").fill(login.name());
        page.getByLabel("Password").fill(login.password());
        button(page, "Sign in").click();
    }

    @Test
    void requestedChangesReturnTheWorkOnANarrowScreen() {
        var title = "CI intent: sent back from a phone";
        var item = submit(title);
        awaitGate(item);
        try (var context = context(360)) {
            var page = signedIn(context, factory.approverToken("code-owner"), "/portal/approvals");
            fits(page);
            link(page, title).click();
            assertThat(page.getByText("on: push")).isVisible();
            fits(page);
            accessible(page);
            for (var evidence : List.of("Open findings", "Evidence when the approval was asked for", "Why tier 3")) {
                assertThat(heading(page, evidence)).isVisible();
            }

            button(page, "Request changes as code-owner").click();
            assertThat(page.getByLabel("Comment")).isFocused();
            assertThat(page.getByText("Say what should change")).isVisible();
            page.getByLabel("Comment").fill("Build pull requests too");
            button(page, "Request changes as code-owner").click();
            assertThat(page.getByText("The gate is already decided or withdrawn")).isVisible();

            link(page, "Open the work item").click();
            assertThat(page.getByRole(
                                    AriaRole.REGION, new Page.GetByRoleOptions().setName("Questions and answers"))
                            .getByText("Build pull requests too"))
                    .isVisible(slow());
            fits(page);
            accessible(page);
            page.navigate("/portal/work-items");
            assertThat(link(page, title)).isVisible();
            fits(page);
        }
        awaitGate(item);
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    @Test
    void anIntentIsSpecifiedApprovedAndTestedWithoutAMouseAndOnANarrowScreen() throws Exception {
        // The other tests of this class start with the Coder.
        factory.restart(Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString()));
        var title = "Greet people, as specified";
        String item;
        try (var wide = context(1280); var narrow = context(360)) {
            var page = signedIn(wide, factory.requesterToken(), "/portal/new");
            page.getByLabel("Repository").selectOption("demo");
            page.getByLabel("What should change?").fill(title);
            button(page, "Submit").click();
            assertThat(heading(page, title)).isVisible();
            assertThat(page).hasURL(Pattern.compile("/work-items/[0-9a-f-]{36}$"));
            item = page.url().substring(page.url().lastIndexOf('/') + 1);
            assertThat(page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Stages")))
                    .containsText("then approval by the requester");

            // The first version, on a phone. An operator who did not ask for the work cannot decide about it.
            var phone = signedIn(narrow, factory.requesterToken(), "/portal/approvals");
            assertThat(link(phone, title)).isVisible(slow());
            fits(phone);
            link(phone, title).click();
            assertThat(heading(phone, "Specification, version 1")).isVisible();
            assertThat(phone.getByText("First draft: people are greeted")).isVisible();
            assertThat(phone.getByText("The greeting is in English")).isVisible();
            fits(phone);
            accessible(phone);
            var gate = phone.url().substring(phone.url().lastIndexOf('/') + 1);
            try (var other = context(1280)) {
                var operator = signedIn(other, factory.operatorToken(), "/portal/approvals/" + gate);
                assertThat(operator.getByText("Only the person who requested this work")).isVisible();
                assertThat(button(operator, "Approve as requester")).hasCount(0);
            }
            button(phone, "Request changes as requester").click();
            assertThat(phone.getByLabel("Comment")).isFocused();
            phone.getByLabel("Comment").fill("Greet them by name");
            button(phone, "Request changes as requester").click();
            assertThat(phone.getByText("The gate is already decided or withdrawn")).isVisible();

            // The second one without a mouse, from the list to the decision.
            link(page.getByRole(AriaRole.NAVIGATION), "Approvals").click();
            // Until the list is asked for again, it can still hold the first gate, which is decided.
            var second = page.locator("a[href*='/approvals/']:not([href$='" + gate + "'])")
                    .filter(new Locator.FilterOptions().setHasText(title));
            assertThat(second).isVisible(slow());
            tabTo(page, second);
            page.keyboard().press("Enter");
            assertThat(heading(page, "Specification, version 2")).isVisible();
            assertThat(page.getByText("Greet them by name")).isVisible();
            assertThat(page.getByText("Before: The greeting exists")).isVisible();
            assertThat(page.getByText("The greeting names the person")).isVisible();
            accessible(page);
            tabTo(page, button(page, "Approve as requester"));
            page.keyboard().press("Enter");
            assertThat(page.getByText("The gate is already decided or withdrawn")).isVisible();

            // The page of the work follows the criteria to the tests.
            link(page, "Open the work item").click();
            var specification =
                    page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Specification").setExact(true));
            assertThat(specification.getByText("Version 2")).isVisible();
            assertThat(specification.getByText("Covered by a test").first()).isVisible(slow());
            assertThat(specification.getByText("No test covers it")).isVisible();
            assertThat(specification.getByText(FakeClaude.COVERING_TEST).first()).isVisible();
            accessible(page);
            phone.navigate("/portal/work-items/" + item);
            assertThat(phone.getByText("No test covers it")).isVisible();
            fits(phone);
        } finally {
            factory.restart(Service.CONTROL_PLANE, Map.of());
        }
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    @Test
    void anOperatorSetsUpAProjectAfterAnInterruptionAndAMemberSubmitsAnIntentToIt() {
        try (var office = context(1280)) {
            var page = signedIn(office, factory.operatorToken(), "/portal/project-setup");
            accessible(page);
            page.getByLabel("Key").fill("payments");
            button(page, "Begin").click();
            page.getByLabel("Name").fill("Payments and refunds");
            assertThat(page.getByLabel("low", new Page.GetByLabelOptions().setExact(true))).isVisible();
            accessible(page);
            // Without a risk class, the step says what it lacks and does not end.
            button(page, "Continue").click();
            assertThat(page.getByText("A project needs a risk class")).isVisible();
            page.getByLabel("low", new Page.GetByLabelOptions().setExact(true)).check();
            assertThat(page.getByText("Your entries are kept.")).isVisible();
        }
        assertThat(projects()).doesNotContain("payments");

        // In another browser, on a phone, and without a mouse.
        String item;
        try (var phone = context(360); var member = context(1280)) {
            var page = signedIn(phone, factory.operatorToken(), "/portal/projects");
            assertThat(link(page, "Go on with payments")).isVisible();
            fits(page);
            tabTo(page, link(page, "Go on with payments"));
            page.keyboard().press("Enter");
            assertThat(page.getByLabel("Name")).hasValue("Payments and refunds");
            assertThat(page.getByLabel("low", new Page.GetByLabelOptions().setExact(true))).isChecked();
            fits(page);
            tabTo(page, button(page, "Continue"));
            page.keyboard().press("Enter");

            assertThat(heading(page, "Step 2 of 5: Workflow template")).isFocused();
            fits(page);
            accessible(page);
            // The arrow keys move within the templates.
            var template = page.getByRole(AriaRole.RADIO, new Page.GetByRoleOptions().setName(Pattern.compile("simple@1\\.1\\.0")));
            page.keyboard().press("Tab");
            for (int i = 0; i < 10 && !template.isChecked(); i++) {
                page.keyboard().press("ArrowDown");
            }
            assertThat(template).isChecked();
            tabTo(page, button(page, "Continue"));
            page.keyboard().press("Enter");

            assertThat(heading(page, "Step 3 of 5: Repositories and people")).isFocused();
            for (var choice : List.of("pr", "e2e-requester", "e2e-code-owner", "e2e-security")) {
                tick(page, group(page, choice.equals("pr") ? "Repositories" : "Members"), choice);
            }
            tick(page, group(page, "Approve as code-owner"), "e2e-code-owner");
            tick(page, group(page, "Approve as security"), "e2e-security");
            fits(page);
            accessible(page);
            tabTo(page, button(page, "Continue"));
            page.keyboard().press("Enter");

            // The template writes no specifications, so its projects have no iterations.
            assertThat(heading(page, "Step 4 of 5: Iterations")).isFocused();
            assertThat(page.getByText("nothing would link requirements to tests")).isVisible();
            fits(page);
            accessible(page);
            tabTo(page, button(page, "Continue"));
            page.keyboard().press("Enter");

            assertThat(heading(page, "Step 5 of 5: Review")).isFocused();
            assertThat(page.getByText("code-owner: e2e-code-owner; security: e2e-security")).isVisible();
            fits(page);
            accessible(page);
            assertThat(projects()).doesNotContain("payments");
            assertThat(button(page, "Create the project")).isEnabled();
            tabTo(page, button(page, "Create the project"));
            page.keyboard().press("Enter");
            assertThat(heading(page, "Payments and refunds")).isVisible();
            assertThat(page).hasURL(Pattern.compile("/projects/payments$"));
            fits(page);
            accessible(page);
            assertThat(projects()).contains("payments");

            var submitting = signedIn(member, factory.requesterToken(), "/portal/new");
            submitting.getByLabel("Repository").selectOption("pr");
            submitting.getByLabel("What should change?").fill("Settle refunds every month\n\nPull request intent");
            button(submitting, "Submit").click();
            assertThat(submitting.getByText("Project payments")).isVisible();
            assertThat(submitting).hasURL(Pattern.compile("/work-items/[0-9a-f-]{36}$"));
            item = submitting.url().substring(submitting.url().lastIndexOf('/') + 1);
            submitting.navigate("/portal/work-items?project=payments");
            assertThat(link(submitting, "Settle refunds every month")).isVisible();
            submitting.navigate("/portal/project-setup");
            assertThat(submitting.getByText("Operators set up projects")).isVisible();
        }
        assertThat(workItem(item).path("workflow").asString()).isEqualTo("simple@1.1.0");
        factory.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
    }

    @Test
    void anIterationIsPlannedOnAPhoneWithoutAMouseApprovedStartedAndClosed() throws Exception {
        // The other tests of this class start with the Coder.
        factory.restart(Service.CONTROL_PLANE, Map.of("ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString()));
        try (var phone = context(360); var office = context(1280)) {
            factory.api().post().uri("/projects").body(Planned.iterating("notes", List.of("notes"))).retrieve().toBodilessEntity();
            var page = signedIn(phone, factory.requesterToken(), "/portal/projects/notes/backlog");
            tabTo(page, link(page, "Write a requirement"));
            page.keyboard().press("Enter");
            page.getByLabel("Title").fill("Greet people by name");
            page.getByLabel("Repository").selectOption("notes");
            button(page, "Add a criterion").click();
            page.getByLabel("What must be true").fill("The greeting names the person");
            fits(page);
            accessible(page);
            button(page, "Save the requirement").click();
            assertThat(heading(page, "1: Greet people by name")).isVisible();
            fits(page);
            accessible(page);

            page.navigate("/portal/projects/notes/iterations");
            page.getByLabel("Goal").fill("People are greeted properly");
            fits(page);
            accessible(page);
            page.keyboard().press("Enter");
            assertThat(heading(page, "Iteration 1")).isFocused();
            tabTo(page, button(page, "Add 1"));
            page.keyboard().press("Enter");
            assertThat(button(page, "Take 1 out")).isVisible();
            assertThat(page.getByText("3 hours of 30 hours")).isVisible();
            fits(page);
            accessible(page);
            assertThat(button(page, "Submit the scope for approval")).isVisible();
            page.reload();
            tabTo(page, button(page, "Submit the scope for approval"));
            page.keyboard().press("Enter");
            assertThat(page.getByText("Scope submitted")).isVisible();
            assertThat(button(page, "Start the iteration")).isHidden();

            var owner = signedIn(office, factory.approverToken("product-owner"), "/portal/approvals");
            assertThat(owner.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(Pattern.compile("1 waits for you"))))
                    .isVisible();
            tabTo(owner, link(owner, "Scope of iteration 1"));
            owner.keyboard().press("Enter");
            assertThat(heading(owner, "Iteration 1")).isFocused();
            accessible(owner);
            tabTo(owner, button(owner, "Approve the scope as product-owner"));
            owner.keyboard().press("Enter");
            assertThat(owner.getByText("Everybody has approved.")).isVisible();

            // It appears without a reload.
            assertThat(button(page, "Start the iteration")).isVisible(slow());
            button(page, "Start the iteration").click();
            assertThat(page.getByText("Active", new Page.GetByTextOptions().setExact(true))).isVisible();
            var work = page.getByRole(
                    AriaRole.REGION, new Page.GetByRoleOptions().setName("Work items").setExact(true));
            assertThat(link(work, "Greet people by name")).isVisible();
            fits(page);
            accessible(page);

            button(page, "End it now").click();
            button(page, "End the iteration").click();
            var returning = page.getByLabel("Return it to the backlog");
            returning.check();
            assertThat(page.getByText("Closing cancels 1 work item")).isVisible();
            fits(page);
            accessible(page);
            button(page, "Close the iteration").click();
            assertThat(page.getByText("Closed", new Page.GetByTextOptions().setExact(true))).isVisible();
            assertThat(page.getByText("Returned to the backlog")).isVisible();
            fits(page);
            accessible(page);
        } finally {
            factory.restart(Service.CONTROL_PLANE, Map.of());
        }
    }

    /** The Tester has no suite, so a reason stands for its evaluation. */
    @Test
    void anOperatorPublishesAVersionTriesItInACanaryAndReleasesIt() {
        var before = inUse("tester");
        String published;
        try (var office = context(1280); var phone = context(360)) {
            var page = signedIn(office, factory.operatorToken(), "/portal/agents");
            assertThat(link(page, "tester " + before)).isVisible();
            assertThat(page.getByText("Loading…")).isHidden();
            accessible(page);
            var narrow = signedIn(phone, factory.operatorToken(), "/portal/agents");
            assertThat(link(narrow, "tester " + before)).isVisible();
            fits(narrow);
            accessible(narrow);

            // From the table to the form without a mouse.
            tabTo(page, link(page, "tester " + before));
            page.keyboard().press("Enter");
            assertThat(heading(page, "tester")).isFocused();
            assertThat(page.getByText("The role has no suite, so no version can be evaluated.")).isVisible();
            accessible(page);
            tabTo(page, page.getByRole(
                    AriaRole.LINK, new Page.GetByRoleOptions().setName("New version").setExact(true)));
            page.keyboard().press("Enter");
            var prompt = page.getByLabel("Prompt");
            assertThat(prompt).isVisible();
            prompt.fill(prompt.inputValue() + "Say what you did not test.\n");
            accessible(page);
            button(page, "Check the version").click();
            assertThat(page.getByText("Write why.")).isVisible();
            page.getByLabel("Why").fill("It hides what it left out");

            // The browser and the portal both ask before the text is lost.
            link(page.getByRole(AriaRole.NAVIGATION), "Dashboard").click();
            assertThat(heading(page, "Leave without publishing?")).isVisible();
            button(page, "Stay here").click();
            button(page, "Check the version").click();
            var added = page.locator("tr[data-kind=added]");
            assertThat(added).hasCount(1);
            assertThat(added).containsText("Say what you did not test.");
            assertThat(button(page, "Publish")).isEnabled();
            accessible(page);
            button(page, "Publish").click();
            assertThat(heading(page, "tester")).isVisible();
            published = before.replaceAll("\\.\\d+$", ".1000");
            assertThat(heading(page, published)).isVisible();
            assertThat(inUse("tester")).isEqualTo(before);

            narrow.navigate("/portal/agents/tester/compare?from=" + before + "&to=" + published);
            assertThat(narrow.locator("tr[data-kind=added]")).hasCount(1);
            fits(narrow);
            accessible(narrow);

            button(page, "Start a canary").first().click();
            var dialog = page.getByRole(AriaRole.DIALOG);
            assertThat(dialog.getByText("Nothing tested this version.")).isVisible();
            dialog.getByLabel("demo", new Locator.GetByLabelOptions().setExact(true)).check();
            dialog.getByLabel("Limit per work item in US dollars").fill("50");
            dialog.getByLabel("Reason").fill("Try it");
            accessible(page);
            button(dialog, "Start a canary").click();
            assertThat(dialog).isHidden();
            assertThat(button(page, "Withdraw the canary")).isVisible();
            assertThat(page.getByText("Too few results to compare.")).isVisible();
            accessible(page);

            // Its work: once one work item counts, it needs a decision.
            var tried = submit("Greet the canary");
            finish(tried);
            assertThat(agents(tried)).contains("tester@" + published);
            page.navigate("/portal/");
            var needs = page.getByRole(AriaRole.REGION, new Page.GetByRoleOptions().setName("Needs you"));
            var ready = link(needs, "Release or withdraw a canary: tester " + published);
            assertThat(ready).isVisible(slow());
            accessible(page);
            ready.click();
            assertThat(page.getByText("1 of the 1 work items from which it is judged")).isVisible();
            narrow.navigate("/portal/agents/tester");
            assertThat(narrow.getByText("1 of the 1 work items from which it is judged")).isVisible();
            fits(narrow);
            accessible(narrow);

            button(page, "Release").first().click();
            assertThat(dialog.getByText("All new work gets it in place of " + before)).isVisible();
            dialog.getByLabel("Reason").fill("It says what it left out");
            button(dialog, "Release").click();
            assertThat(page.getByText("New work gets " + published)).isVisible();
            assertThat(button(page, "Withdraw the canary")).isHidden();
            link(page.getByRole(AriaRole.NAVIGATION), "Dashboard").click();
            assertThat(needs).isVisible();
            assertThat(ready).isHidden(hiddenSlow());
        }
        // Everywhere now, without a restart.
        var next = submit("Greet everybody after the release");
        finish(next);
        assertThat(agents(next)).contains("tester@" + published);
        factory.api().post().uri("/agents/tester/releases").body(Map.of("version", before)).retrieve().toBodilessEntity();
    }

    @Test
    void aSecondOperatorApprovesAVersionWithAnAdditionalTool() {
        var before = inUse("reviewer");
        var published = before.replaceAll("\\.\\d+$", ".1000");
        var waits = "Approve or decline an agent version: reviewer " + published;
        try (var one = context(1280); var other = context(360)) {
            var publisher = signedIn(one, factory.operatorToken(), "/portal/agents/reviewer/new?from=" + before);
            publisher.getByLabel("write_file").check();
            publisher.getByLabel("Why").fill("It may fix typing errors");
            button(publisher, "Check the version").click();
            assertThat(publisher.getByText("A second person must approve it")).isVisible();
            assertThat(publisher.getByText("New: write_file.")).isVisible();
            accessible(publisher);
            button(publisher, "Publish").click();
            assertThat(publisher.getByText("another operator must approve it")).isVisible();
            assertThat(button(publisher, "Approve the tools")).hasCount(0);
            accessible(publisher);

            var second = signedIn(other, factory.secondOperatorToken(), "/portal/");
            assertThat(link(second, waits)).isVisible();
            fits(second);
            tabTo(second, link(second, waits));
            second.keyboard().press("Enter");
            var card = second.getByRole(
                    AriaRole.REGION, new Page.GetByRoleOptions().setName(published + " waits for a second person"));
            assertThat(card.getByRole(AriaRole.LISTITEM)).hasText("write_file");
            assertThat(card.getByRole(AriaRole.ROW, new Locator.GetByRoleOptions().setName(Pattern.compile("^Tools"))))
                    .containsText("read_file, run_command, write_file");
            fits(second);
            accessible(second);
            tabTo(second, button(second, "Approve the tools"));
            second.keyboard().press("Enter");
            var dialog = second.getByRole(AriaRole.DIALOG);
            fits(second);
            button(dialog, "Approve the tools").click();
            assertThat(card).isHidden();
            assertThat(second.getByText("Approved by a second person")).isVisible();
            link(second.getByRole(AriaRole.NAVIGATION), "Dashboard").click();
            assertThat(heading(second, "Needs you")).isVisible();
            assertThat(link(second, waits)).isHidden(hiddenSlow());
            // The page of the publisher follows by itself.
            assertThat(publisher.getByText("Approved by a second person")).isVisible(slow());
        }
        assertThat(inUse("reviewer")).isEqualTo(before);
    }

    /** The released version of the role. */
    @Test
    void anOperatorOpensARunFromItsWorkItemReadsADeniedCallDownloadsTheTraceAndReplaysIt() throws Exception {
        var item = submit("Forbidden intent: leave a key");
        var run = await().atMost(Duration.ofSeconds(120))
                .until(
                        () -> factory.api().get().uri("/work-items/{id}/usage", item).retrieve()
                                .body(JsonNode.class).path("runs").path(0),
                        first -> first.path("status").asString().equals("SUCCEEDED"))
                .path("runId")
                .asString();
        try (var context = context(1280)) {
            var page = signedIn(context, factory.operatorToken(), "/portal/work-items/" + item);
            link(page, run).click();
            assertThat(page).hasURL(Pattern.compile("/runs/" + run));
            assertThat(heading(page, "coder")).isVisible();

            page.getByLabel("Only policy steps").check();
            var denied = page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("write_file")).first();
            assertThat(denied).containsText("Denied");
            denied.click();
            var detail = page.getByRole(
                    AriaRole.REGION, new Page.GetByRoleOptions().setName("Selected step"));
            assertThat(detail).containsText("must not match 'secret/**'");
            assertThat(detail).containsText("secret/key.txt", containsSlow());
            accessible(page);

            var download = page.waitForDownload(() -> button(page, "Download trace").click());
            assertThat(Files.readString(download.path())).contains("asf-run-trace/1", "secret/key.txt");

            button(page, "Replay run").click();
            var dialog = page.getByRole(AriaRole.DIALOG);
            assertThat(dialog).containsText("costs money, up to $");
            button(dialog, "Replay run").click();
            assertThat(page).not().hasURL(Pattern.compile("/runs/" + run));
            assertThat(page.getByText("A replay of run")).isVisible(slow());
            assertThat(link(page, run)).isVisible();
            assertThat(page.getByText("Succeeded").first()).isVisible(slow());
            page.setViewportSize(360, 800);
            fits(page);
            accessible(page);

            // The list of runs, on a phone and with the keyboard alone.
            page.navigate("/portal/runs?purpose=REPLAY");
            assertThat(heading(page, "Agent runs")).isVisible();
            var row = link(page, "coder").first();
            assertThat(row).isVisible();
            fits(page);
            accessible(page);
            tabTo(page, row);
            page.keyboard().press("Enter");
            assertThat(page.getByText("A replay of run")).isVisible(slow());
        }
        // By now the work item may be done, which cannot be cancelled: then there is nothing left to stop.
        factory.api().post().uri("/work-items/{id}/cancel", item).exchange((_, response) -> response.getStatusCode());
    }

    private static String inUse(String role) {
        return factory.api().get().uri("/agents/{role}", role).retrieve().body(JsonNode.class).path("released").asString();
    }

    private static List<String> agents(String item) {
        return factory.api().get().uri("/work-items/{id}/usage", item).retrieve().body(JsonNode.class).path("agents")
                .valueStream()
                .map(agent -> agent.path("role").asString() + "@" + agent.path("version").asString())
                .toList();
    }

    /** Approves the gates of the work item until it is done. */
    /**
     * A factory of its own, whose repository has an application. A person opens its preview from the approval; a page
     * of it can do nothing in their name; it shows a new version after a reload, says when it ended and ends with the
     * sign-out. The preview is at a name below {@code localhost}, which the browser resolves to this machine.
     */
    @Test
    void aPreviewOpensFromTheApprovalAndCannotActForThePersonWhoLooks(@TempDir Path own) throws Exception {
        VerificationIT.buildDoorImage(Factory.containerCli());
        var repositories = own.resolve("previewed-repositories.yaml");
        Files.writeString(repositories, """
                asf.sandbox.repositories.app:
                  url: %s
                  preview:
                    start: [java, App.java]
                    port: 8080
                    ready: /greet
                """.formatted(own.resolve("demo")));
        var settings = Map.of(
                Service.CONTROL_PLANE,
                Map.of("ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString(),
                        "ASF_REPOSITORIES_FILE", repositories.toString()),
                Service.EXECUTION,
                Map.of("ASF_REPOSITORIES_FILE", repositories.toString(),
                        "ASF_SANDBOX_EGRESS_PROXY_IMAGE", VerificationIT.DOOR_IMAGE));
        try (var model = new FakeClaude();
                var previewed =
                        new Factory(model.url(), own, VerificationIT::application, "test-key", settings)) {
            previewed.start();
            var title = "Preview intent: greet";
            var item = previewed.api().post().uri("/intents")
                    .body(Map.of("repository", "app", "text", title))
                    .retrieve().body(JsonNode.class).path("id").asString();
            awaitOpenGate(previewed, item);
            var address = previewed.url(Service.CONTROL_PLANE);
            try (var context = browser.newContext(new Browser.NewContextOptions()
                    .setBaseURL(address).setViewportSize(1280, 800))) {
                var portal = context.newPage();
                portal.navigate("/portal/approvals");
                var login = previewed.loginOf(previewed.approverToken("code-owner"));
                portal.getByLabel("User name").fill(login.name());
                portal.getByLabel("Password").fill(login.password());
                button(portal, "Sign in").click();
                link(portal, title).click();
                button(portal, "Start a preview").click();
                assertThat(button(portal, "Open the preview")).isVisible(slow());
                accessible(portal);

                var preview = context.waitForPage(() -> button(portal, "Open the preview").click());
                var body = preview.locator("body");
                assertThat(body).containsText("hello one", containsSlow());
                assertThat(previewed.sandboxes()).anyMatch(name -> name.endsWith("-door"));
                assertThat(preview).hasURL(Pattern.compile("^http://p-" + item + "\\.preview\\.localhost:.*"));

                // Neither the API nor anything else than its own address.
                for (var elsewhere : List.of(address + "/work-items", address + "/session", "https://example.com/")) {
                    var outcome = (String) preview.evaluate(
                            "url => fetch(url, {credentials: 'include'}).then(() => 'answered', () => 'refused')",
                            elsewhere);
                    assertThat(outcome).as(elsewhere).isEqualTo("refused");
                }
                // A cookie for the domain above reaches neither the portal nor the API.
                preview.evaluate("() => { document.cookie = 'asf_session=planted; Domain=localhost; path=/'; "
                        + "document.cookie = 'asf_session=planted; Domain=preview.localhost; path=/'; }");
                assertThat(context.cookies(address))
                        .filteredOn(cookie -> cookie.name.equals("asf_session"))
                        .singleElement()
                        .satisfies(cookie -> assertThat(cookie.value).isNotEqualTo("planted"));
                var worker = (String) preview.evaluate(
                        "() => navigator.serviceWorker.register('/sw.js').then(() => 'registered', () => 'refused')");
                assertThat(worker).isEqualTo("refused");

                // A new version, at the same address.
                button(portal, "Request changes as code-owner").click();
                portal.getByLabel("Comment").fill("Please say two");
                button(portal, "Request changes as code-owner").click();
                assertThat(portal.getByText("The gate is already decided or withdrawn")).isVisible();
                awaitOpenGate(previewed, item);
                await().atMost(Duration.ofSeconds(120)).ignoreExceptions().until(() -> {
                    preview.reload();
                    return body.innerText().contains("hello two");
                });

                portal.navigate("/portal/work-items/" + item);
                button(portal, "Stop the preview").click();
                await().atMost(Duration.ofSeconds(60)).until(() -> {
                    preview.reload();
                    return body.innerText().contains("The preview has ended");
                });

                button(portal, "Start a preview").click();
                assertThat(button(portal, "Open the preview")).isVisible(slow());
                var again = context.waitForPage(() -> button(portal, "Open the preview").click());
                assertThat(again.locator("body")).containsText("hello two", containsSlow());
                button(portal, "Sign out").click();
                assertThat(portal.getByLabel("Password")).isVisible();
                again.reload();
                assertThat(again.locator("body")).containsText("No preview is open here");
            }
            previewed.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
            await().atMost(Duration.ofSeconds(90)).until(() -> previewed.sandboxes("--all").isEmpty());
        }
    }

    /** In a factory of its own: the project takes a repository that other tests submit to. */
    @Test
    void anOperatorAddsAGateToAWorkflowPublishesItAndTheNextWorkItemFollowsIt(@TempDir Path own) throws Exception {
        var settings = Map.of(Service.CONTROL_PLANE, Map.of(
                "ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString(),
                "ASF_WORKFLOWS_DIR", Factory.shippedWorkflows().toString()));
        try (var model = new FakeClaude();
                var publishing = new Factory(model.url(), own, Factory::writeReadme, "test-key", settings)) {
            publishing.start();
            publishing.api().post().uri("/projects").body(Map.of(
                            "key", "shop",
                            "name", "Shop",
                            "riskClass", "low",
                            "workflow", "simple@2.0.0",
                            "repositories", List.of("demo"),
                            "members", List.of("e2e-requester", "e2e-code-owner", "e2e-security"),
                            "approvers",
                            Map.of("code-owner", List.of("e2e-code-owner"), "security", List.of("e2e-security"))))
                    .retrieve()
                    .toBodilessEntity();
            try (var context = browser.newContext(new Browser.NewContextOptions()
                    .setBaseURL(publishing.url(Service.CONTROL_PLANE))
                    .setViewportSize(1280, 800))) {
                var page = context.newPage();
                page.navigate("/portal/workflows/simple/2.0.0");
                var login = publishing.loginOf(publishing.operatorToken());
                page.getByLabel("User name").fill(login.name());
                page.getByLabel("Password").fill(login.password());
                button(page, "Sign in").click();

                assertThat(heading(page, "simple@2.0.0")).isVisible();
                accessible(page);
                button(page, "New version from this").click();
                assertThat(heading(page, "Draft of simple")).isVisible();
                button(page, "2. implement").click();
                page.getByLabel("People decide after this stage").check();
                page.getByRole(AriaRole.COMBOBOX, new Page.GetByRoleOptions().setName("code-owner").setExact(true))
                        .selectOption("0");
                page.getByLabel(Pattern.compile("^Shop \\(shop\\)")).check();
                button(page, "Save").click();
                // Once the saved draft was checked.
                assertThat(button(page, "Publish…"))
                        .isEnabled(new LocatorAssertions.IsEnabledOptions().setTimeout(SLOW));
                accessible(page);
                button(page, "Publish…").click();
                var dialog = page.getByRole(AriaRole.DIALOG);
                assertThat(dialog).containsText("Work that is running keeps the version");
                dialog.getByLabel("Why").fill("Look at the change earlier");
                button(dialog, "Publish").click();
                // The page of the version; its number is also in the headings of the draft that is left.
                assertThat(page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions()
                        .setName("simple@2.0.1000")
                        .setExact(true))).isVisible();
                accessible(page);

                // The pages of workflows on a phone, and to the list without a mouse.
                page.setViewportSize(360, 800);
                fits(page);
                accessible(page);
                page.navigate("/portal/workflows");
                assertThat(link(page, "simple@2.0.1000")).isVisible();
                fits(page);
                accessible(page);
                tabTo(page, link(page, "simple@2.0.1000"));
                page.keyboard().press("Enter");
                button(page, "New version from this").click();
                assertThat(heading(page, "Draft of simple")).isVisible();
                button(page, "2. implement").click();
                assertThat(page.getByLabel("People decide after this stage")).isChecked();
                fits(page);
                accessible(page);
                page.setViewportSize(1280, 800);

                page.navigate("/portal/new");
                page.getByLabel("Repository").selectOption("demo");
                page.getByLabel("What should change?").fill("Follow the published version");
                button(page, "Submit").click();
                assertThat(page).hasURL(Pattern.compile("/work-items/[0-9a-f-]{36}$"));
                assertThat(page.getByText("simple@2.0.1000")).isVisible();
                var item = page.url().substring(page.url().lastIndexOf('/') + 1);
                publishing.api().post().uri("/work-items/{id}/cancel", item).retrieve().toBodilessEntity();
                await().atMost(Duration.ofSeconds(90)).until(() -> publishing.sandboxes("--all").isEmpty());
            }
        }
    }

    @Test
    void anApproverSignsAChangeWithTheirPasswordAndTheRecordSaysSo(@TempDir Path own) throws Exception {
        var workflows = Files.createDirectory(own.resolve("signed-workflows"));
        Files.writeString(workflows.resolve("signed-1.0.0.yaml"), """
                workflow: signed
                version: 1.0.0
                stages:
                  - id: implement
                    agent: coder
                  - id: test
                    agent: tester
                    gate:
                      return-to: implement
                      signature: true
                      approvers: { code-owner: 0 }
                """);
        var settings = Map.of(Service.CONTROL_PLANE, Map.of(
                "ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString(),
                "ASF_WORKFLOWS_DIR", workflows.toString(),
                "ASF_WORKFLOW", "signed"));
        try (var model = new FakeClaude();
                var signing = new Factory(model.url(), own, Factory::writeReadme, "test-key", settings)) {
            signing.start();
            var item = signing.api().post().uri("/intents")
                    .body(Map.of("repository", "demo", "text", "CI intent: signed"))
                    .retrieve()
                    .body(JsonNode.class)
                    .path("id")
                    .asString();
            awaitOpenGate(signing, item);
            try (var context = browser.newContext(new Browser.NewContextOptions()
                    .setBaseURL(signing.url(Service.CONTROL_PLANE))
                    .setViewportSize(1280, 800))) {
                var page = context.newPage();
                var login = signing.loginOf(signing.approverToken("code-owner"));
                page.navigate("/portal/approvals");
                page.getByLabel("User name").fill(login.name());
                page.getByLabel("Password").fill(login.password());
                button(page, "Sign in").click();
                link(page, "CI intent: signed").click();

                button(page, "Sign and approve as code-owner").click();
                assertThat(page.getByLabel("Your password")).isFocused();
                accessible(page);
                page.getByLabel("Your password").fill("not the password");
                button(page, "Sign and approve as code-owner").click();
                assertThat(page.getByText("The password is wrong")).isVisible();
                page.getByLabel("Your password").fill(login.password());
                button(page, "Sign and approve as code-owner").click();

                assertThat(page.getByText("Signed: “I approve this change as code-owner”")).isVisible();
                var decision = signing.api().get().uri("/work-items/{id}/gates", item)
                        .retrieve()
                        .body(JsonNode.class)
                        .get(0)
                        .path("decisions")
                        .get(0);
                org.assertj.core.api.Assertions.assertThat(decision.path("approver").asString())
                        .isEqualTo(login.name());
                org.assertj.core.api.Assertions.assertThat(decision.path("meaning").asString())
                        .isEqualTo("I approve this change as code-owner");
            }
            await().atMost(Duration.ofSeconds(90)).until(() -> signing.sandboxes("--all").isEmpty());
        }
    }

    @Test
    void aReleaseIsPreparedExplainedSubmittedAndSignedInTheBrowser(@TempDir Path own) throws Exception {
        var workflows = Files.createDirectory(own.resolve("releasing-workflows"));
        var shipped = Files.readString(Factory.shippedWorkflows().resolve("simple-2.0.0.yaml"));
        Files.writeString(
                workflows.resolve("releasing-1.0.0.yaml"),
                shipped.replace("workflow: simple", "workflow: releasing").replace("version: 2.0.0", "version: 1.0.0")
                        + """
                        release:
                          approvers: [product-owner]
                          signature: true
                          audit-pack: true
                        """);
        var settings = Map.of(Service.CONTROL_PLANE, Map.of(
                "ASF_PORTAL_DIR", ROOT.resolve("portal/dist").toString(),
                "ASF_WORKFLOWS_DIR", workflows.toString(),
                "ASF_WORKFLOW", "releasing"));
        try (var model = new FakeClaude();
                var releasing = new Factory(model.url(), own, Factory::writeReadme, "test-key", settings)) {
            releasing.start();
            var project = Planned.project("released", "releasing@1.0.0", List.of("pr"));
            project.put("members", List.of("e2e-requester", "e2e-code-owner", "e2e-security", "e2e-product-owner"));
            project.put("approvers", Map.of(
                    "code-owner", List.of("e2e-code-owner"),
                    "security", List.of("e2e-security"),
                    "product-owner", List.of("e2e-product-owner")));
            releasing.api().post().uri("/projects").body(project).retrieve().toBodilessEntity();
            var from = releasing.github().commit("acme/pr", "main", "first.txt", "first", "ann-gh");
            releasing.github().commit("acme/pr", "main", "second.txt", "second", "ann-gh");

            var requester = releasing.loginOf(releasing.requesterToken());
            var manager = releasing.loginOf(releasing.approverToken("product-owner"));
            try (var context = browser.newContext(new Browser.NewContextOptions()
                    .setBaseURL(releasing.url(Service.CONTROL_PLANE))
                    .setViewportSize(1280, 800))) {
                var page = context.newPage();
                page.navigate("/portal/projects/released/releases");
                page.getByLabel("User name").fill(requester.name());
                page.getByLabel("Password").fill(requester.password());
                button(page, "Sign in").click();
                page.getByLabel("Version", new Page.GetByLabelOptions().setExact(true)).fill("1.0");
                page.getByLabel("Start after, in pr").fill(from);
                button(page, "Prepare").click();

                var statement = page.getByLabel("Statement", new Page.GetByLabelOptions().setExact(true));
                assertThat(statement).isVisible(new LocatorAssertions.IsVisibleOptions().setTimeout(SLOW));
                assertThat(button(page, "Submit for sign-off")).isDisabled();
                accessible(page);
                page.getByRole(AriaRole.CHECKBOX).check();
                statement.fill("A fix that could not wait for the factory.");
                button(page, "State it").click();
                assertThat(page.getByText("Nothing holds it.")).isVisible();
                button(page, "Submit for sign-off").click();
                assertThat(page.getByText("Waiting for sign-off")).isVisible();
                button(page, "Sign out").click();

                page.getByLabel("User name").fill(manager.name());
                page.getByLabel("Password").fill(manager.password());
                button(page, "Sign in").click();
                assertThat(button(page, "Sign out")).isVisible();
                page.navigate("/portal/approvals");
                link(page, "Release 1.0").click();
                page.getByLabel("Your password").fill(manager.password());
                accessible(page);
                button(page, "Sign and approve 1.0 as product-owner").click();

                assertThat(page.getByText("signed: “I approve this release as product-owner”")).isVisible();
                assertThat(page.getByText("Signed", new Page.GetByTextOptions().setExact(true))).isVisible();
                assertThat(button(page, "Download the audit pack")).isVisible();
            }
        }
    }

    @Test
    void anOperatorDescribesACampaignChoosesTheRepositoryAndStartsItFromItsPage() {
        try (var context = context(360)) {
            var page = signedIn(context, factory.operatorToken(), "/portal/campaigns");
            link(page, "New campaign").click();
            page.getByLabel("Title").fill("Rename the demo");
            page.getByLabel("Instructions").fill("Call it an example.");
            page.getByLabel("Acceptance criteria").fill("No file calls it a demo");
            page.getByLabel("What makes a repository affected").selectOption("text");
            page.getByLabel("Text", new Page.GetByLabelOptions().setExact(true)).fill("A demo");
            accessible(page);
            fits(page);
            button(page, "Create and search").click();

            assertThat(heading(page, "Rename the demo")).isVisible(slow());
            var choose = page.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("Choose pr"));
            assertThat(page.getByText("Searching:")).isHidden(hiddenSlow());
            choose.check();
            page.getByRole(AriaRole.CHECKBOX, new Page.GetByRoleOptions().setName("In the pilot: pr")).check();
            button(page, "Save the choice").click();
            button(page, "Start the campaign").click();
            var dialog = page.getByRole(AriaRole.DIALOG);
            assertThat(dialog).containsText("Starting approves the brief");
            accessible(page);
            button(dialog, "Start the campaign").click();

            assertThat(link(page, "Work item of pr")).isVisible(slow());
            accessible(page);
            fits(page);
            link(page, "Work item of pr").click();
            assertThat(link(page, "Rename the demo")).isVisible(slow());

            var campaign = factory.api().get().uri("/campaigns").retrieve().body(JsonNode.class).get(0);
            var id = campaign.path("id").asString();
            var revision = factory.api().get().uri("/campaigns/{id}", id).retrieve()
                    .body(JsonNode.class).path("revision").asInt();
            factory.api().post().uri("/campaigns/{id}/end", id)
                    .body(Map.of("revision", revision, "cancelWork", true))
                    .retrieve().toBodilessEntity();
        }
    }

    private static void awaitOpenGate(Factory factory, String item) {
        await().atMost(Duration.ofSeconds(180)).until(() -> {
            var gates = factory.api().get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
            return gates.valueStream().anyMatch(gate -> gate.path("status").asString().equals("OPEN"));
        });
    }

    private static void finish(String item) {
        await().atMost(Duration.ofSeconds(180)).until(() -> {
            var status = workItem(item).path("status").asString();
            if (status.equals("AWAITING_APPROVAL")) {
                factory.approve(item);
            }
            return status.equals("DONE");
        });
    }

    private static List<String> projects() {
        return factory.api().get().uri("/projects").retrieve().body(JsonNode.class).path("projects").valueStream()
                .map(project -> project.path("key").asString())
                .toList();
    }

    /** The name is the start of a pattern that the browser reads, which knows no quoting. */
    private static Locator group(Page page, String name) {
        return page.getByRole(
                AriaRole.GROUP, new Page.GetByRoleOptions().setName(Pattern.compile("^" + name)));
    }

    /** Ticks a box with the keyboard alone. */
    private static void tick(Page page, Locator within, String name) {
        var box = within.getByRole(AriaRole.CHECKBOX, new Locator.GetByRoleOptions().setName(name).setExact(true));
        assertThat(box).isVisible();
        tabTo(page, box);
        page.keyboard().press("Space");
        assertThat(box).isChecked();
    }

    private static BrowserContext context(int width) {
        return browser.newContext(new Browser.NewContextOptions()
                .setBaseURL(factory.url(Service.CONTROL_PLANE))
                .setViewportSize(width, 800));
    }

    private Page page(BrowserContext context) {
        var page = context.newPage();
        page.onRequest(request -> requests.add(request.url()));
        page.onConsoleMessage(message -> complaints.add(message.text()));
        return page;
    }

    /** Opens a page of the portal; with the token of a user it signs in first, as the login screen asks for. */
    private Page signedIn(BrowserContext context, String token, String address) {
        var page = page(context);
        page.navigate(address);
        if (token != null) {
            fillIn(page, token);
        }
        assertThat(button(page, "Sign out")).isVisible();
        return page;
    }

    /** Signs in the user who has this token for the API. */
    private static void fillIn(Page page, String token) {
        var login = factory.loginOf(token);
        page.getByLabel("User name").fill(login.name());
        page.getByLabel("Password").fill(login.password());
        button(page, "Sign in").click();
    }

    private static Locator button(Page page, String name) {
        return page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator button(Locator within, String name) {
        return within.getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(name).setExact(true));
    }

    private static Locator link(Page page, String name) {
        return page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(name));
    }

    private static Locator link(Locator within, String name) {
        return within.getByRole(AriaRole.LINK, new Locator.GetByRoleOptions().setName(name));
    }

    private static Locator heading(Page page, String name) {
        return page.getByRole(AriaRole.HEADING, new Page.GetByRoleOptions().setName(name));
    }

    private static LocatorAssertions.IsVisibleOptions slow() {
        return new LocatorAssertions.IsVisibleOptions().setTimeout(SLOW);
    }

    private static LocatorAssertions.IsHiddenOptions hiddenSlow() {
        return new LocatorAssertions.IsHiddenOptions().setTimeout(SLOW);
    }

    private static LocatorAssertions.ContainsTextOptions containsSlow() {
        return new LocatorAssertions.ContainsTextOptions().setTimeout(SLOW);
    }

    /** Presses Tab until the element has the focus, which must be visible there. */
    private static void tabTo(Page page, Locator target) {
        for (int i = 0; i < 60; i++) {
            page.keyboard().press("Tab");
            if ((boolean) target.evaluate("element => element === document.activeElement")) {
                assertThat((String) target.evaluate("element => getComputedStyle(element).outlineStyle"))
                        .isEqualTo("solid");
                return;
            }
        }
        throw new AssertionError("Tab does not reach " + target);
    }

    /** Nothing but the lines of a change may be wider than the screen. */
    private static void fits(Page page) {
        assertThat((int) page.evaluate("() => document.scrollingElement.scrollWidth - window.innerWidth"))
                .as("pixels beyond the screen on " + page.url())
                .isLessThanOrEqualTo(0);
    }

    /**
     * Also keeps a picture of the page in {@code target/portal}. The script is evaluated by the driver and not by the
     * page, whose policy would refuse it.
     */
    @SuppressWarnings("unchecked")
    private static void accessible(Page page) {
        page.screenshot(new Page.ScreenshotOptions()
                .setFullPage(true)
                .setPath(Path.of("target/portal/%02d.png".formatted(PICTURES.incrementAndGet()))));
        page.evaluate(axe);
        var violations = (List<Object>) page.evaluate("""
                async () => (await axe.run()).violations.map(
                    v => v.id + ': ' + v.nodes.map(n => n.html + ' ' + n.failureSummary).join('; '))""");
        assertThat(violations).as(page.url()).isEmpty();
    }

    private static String submit(String text) {
        return factory.api()
                .post()
                .uri("/intents")
                .body(Map.of("repository", "demo", "text", text))
                .retrieve()
                .body(JsonNode.class)
                .path("id")
                .asString();
    }

    private static JsonNode workItem(String id) {
        return factory.api().get().uri("/work-items/{id}", id).retrieve().body(JsonNode.class);
    }

    private static void awaitGate(String item) {
        await().atMost(Duration.ofSeconds(120)).until(() -> {
            var gates = factory.api().get().uri("/work-items/{id}/gates", item).retrieve().body(JsonNode.class);
            return !gates.isEmpty() && gates.get(0).path("status").asString().equals("OPEN");
        });
    }
}
