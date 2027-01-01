package dev.asf.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import jakarta.persistence.Entity;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.event.DomainEvent;
import org.albertsanso.commons.query.DomainQuery;
import org.albertsanso.commons.query.DomainQueryHandler;

/**
 * The rules on packages and access. Packages are {@code dev.asf.<context>.<layer>}; which classes a rule is applied
 * to follows from the names of the modules, see {@link ArchitectureTest}.
 */
final class ArchitectureRules {

    /** Groups: the context, and what follows its {@code core} package. */
    private static final Pattern CORE = Pattern.compile("dev\\.asf\\.([a-z]+)\\.core(?:\\.(.*))?");

    private static final String LAYOUT = "AGENTS.md \"Architecture\", layout of a core module";
    private static final String DEPENDENCIES = "AGENTS.md \"Architecture\", what a core module uses";
    private static final String INBOUND = "AGENTS.md \"Architecture\", inbound adapters reach a core through the buses";
    private static final String PERSISTENCE = "AGENTS.md \"Architecture\", persistence";

    private static final String MERGING = "AGENTS.md \"Architecture\", one place merges pull requests";

    private ArchitectureRules() {}

    /** The GitHub App may merge anything that a rule of the platform does not keep from it, so one place asks. */
    static ArchRule onlyTheLookAtAPullRequestMerges() {
        return noClasses()
                .that()
                .doNotHaveFullyQualifiedName(
                        "dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommandHandler")
                .should()
                .callMethodWhere(DescribedPredicate.describe(
                        "is SourceHost.merge",
                        (com.tngtech.archunit.core.domain.JavaMethodCall call) -> call.getName().equals("merge")
                                && call.getTargetOwner()
                                        .isAssignableTo(
                                                "dev.asf.changedelivery.core.domain.port.SourceHost")))
                .because(MERGING);
    }

    // ------------------------------------------------------------------------------------------ places in a core

    static ArchRule messagesAndHandlersLieInThePackageOfTheirUseCase() {
        return classes()
                .that(are("are commands, queries or their handlers", type -> isMessage(type) || isHandler(type)))
                .should(satisfy("lie in <core>.application.<message without its suffix>", (type, events) -> {
                    var useCase = message(type).replaceAll("(Command|Query)$", "").toLowerCase(Locale.ROOT);
                    if (!inCore(type, "application." + useCase)) {
                        violation(events, type, "is not in the package application." + useCase);
                    }
                }))
                .because(LAYOUT);
    }

    static ArchRule aUseCasePackageHoldsOneMessageAndItsHandler() {
        return classes()
                .that(are("are in a use case package", type -> useCase(type) != null))
                .should(satisfy("share it with one command or query and its handler", (type, events) -> {
                    var messages = type.getPackage().getClasses().stream()
                            .filter(other -> other.isTopLevelClass() && isMessage(other))
                            .map(JavaClass::getSimpleName)
                            .sorted()
                            .toList();
                    var handlers = type.getPackage().getClasses().stream()
                            .filter(other -> other.isTopLevelClass() && isHandler(other))
                            .map(JavaClass::getSimpleName)
                            .sorted()
                            .toList();
                    if (messages.size() != 1 || !handlers.equals(List.of(messages.getFirst() + "Handler"))) {
                        violation(events, type, "is in a package with the messages " + messages
                                + " and the handlers " + handlers);
                    }
                }))
                .because(LAYOUT);
    }

    static ArchRule entitiesLieInDomainModel() {
        return classes()
                .that()
                .areAssignableTo(org.albertsanso.commons.model.Entity.class)
                .should(satisfy("lie in <core>.domain.model", (type, events) -> {
                    if (!inCore(type, "domain.model")) {
                        violation(events, type, "is an entity outside domain.model");
                    }
                }))
                .because(LAYOUT);
    }

    static ArchRule domainEventsLieInDomainEvent() {
        return classes()
                .that()
                .areAssignableTo(DomainEvent.class)
                .should(satisfy("lie in <core>.domain.event", (type, events) -> {
                    if (!inCore(type, "domain.event")) {
                        violation(events, type, "is a domain event outside domain.event");
                    }
                }))
                .because(LAYOUT);
    }

    static ArchRule domainPortHoldsOnlyInterfaces() {
        return classes()
                .that(are("are top-level classes of domain.port", type -> type.isTopLevelClass() && isPort(type)))
                .should()
                .beInterfaces()
                .because(LAYOUT);
    }

    static ArchRule interfacesOutsideDomainPortAreSealed() {
        return classes()
                .that(are(
                        "are top-level interfaces of a core outside domain.port",
                        type -> type.isTopLevelClass()
                                && type.isInterface()
                                && !type.isAnnotation()
                                && core(type) != null
                                && !isPort(type)))
                .should(satisfy("be sealed, as any other is a port", (type, events) -> {
                    if (!type.reflect().isSealed()) {
                        violation(events, type, "is an unsealed interface outside domain.port");
                    }
                }))
                .because(LAYOUT);
    }

    // ------------------------------------------------------------------------------------ dependencies of a core

    static ArchRule domainDoesNotUseApplication() {
        return forbid(
                "are in domain",
                type -> inCoreBelow(type, "domain"),
                "use application",
                (origin, target) -> sameContext(origin, target) && inCoreBelow(target, "application"),
                DEPENDENCIES);
    }

    static ArchRule theRootPackageDoesNotUseApplication() {
        return forbid(
                "are in the root package of a core",
                ArchitectureRules::isInRootOfCore,
                "use application",
                (origin, target) -> sameContext(origin, target) && inCoreBelow(target, "application"),
                DEPENDENCIES);
    }

    static ArchRule useCasesDoNotUseEachOther() {
        return forbid(
                "are in a use case package",
                type -> useCase(type) != null,
                "use another use case",
                (origin, target) -> sameContext(origin, target)
                        && useCase(target) != null
                        && !useCase(target).equals(useCase(origin)),
                DEPENDENCIES);
    }

    static ArchRule aCoreDoesNotUseItsOwnApi() {
        return forbid(
                "are in a core",
                type -> core(type) != null,
                "use the api of their own context",
                (origin, target) -> sameContext(origin, target) && layer(target).equals("api"),
                DEPENDENCIES);
    }

    static ArchRule aCoreUsesOtherContextsOnlyThroughTheirApi() {
        return forbid(
                "are in a core",
                type -> core(type) != null,
                "use another context other than through its api",
                (origin, target) -> !context(target).isEmpty()
                        && !sameContext(origin, target)
                        && !layer(target).equals("api")
                        // The shared kernel.
                        && !(context(target).equals("platform") && layer(target).equals("kernel")),
                DEPENDENCIES);
    }

    // ---------------------------------------------------------------------------------- what reaches into a core

    static ArchRule inboundAdaptersUseNoHandlers() {
        return inbound("use handlers", ArchitectureRules::isHandler);
    }

    static ArchRule inboundAdaptersUseNoPorts() {
        return inbound("use ports", ArchitectureRules::isPort);
    }

    static ArchRule inboundAdaptersUseNoDomainEvents() {
        return inbound("use domain events", type -> inCore(type, "domain.event"));
    }

    static ArchRule inboundAdaptersUseNoAggregates() {
        return inbound(
                "use aggregates or entities",
                type -> type.isAssignableTo(org.albertsanso.commons.model.Entity.class));
    }

    /** A domain service is what is left in the root package of a core: no read model and no exception. */
    static ArchRule inboundAdaptersUseNoDomainServices() {
        return inbound(
                "use domain services",
                type -> isInRootOfCore(type)
                        && !type.isRecord()
                        && !type.isEnum()
                        && !type.isInterface()
                        && !type.isAssignableTo(Throwable.class));
    }

    static ArchRule clientsUseNoCore() {
        return noClasses()
                .should()
                .dependOnClassesThat(are("are in a core", type -> core(type) != null))
                .because("AGENTS.md \"Architecture\", a client implements the api over HTTP");
    }

    /** The sign-in knows users only through its own interface, and no bounded context. */
    static ArchRule theSignInOfThePortalUsesOnlyThePlatform() {
        return forbid(
                "are in dev.asf.platform.portal",
                type -> context(type).equals("platform") && layer(type).equals("portal"),
                "use a bounded context or a runtime",
                (_, target) -> !context(target).isEmpty() && !context(target).equals("platform"),
                "AGENTS.md \"Architecture\", the platform knows no bounded context");
    }

    // ----------------------------------------------------------------------------------------------- persistence

    static ArchRule jpaEntitiesAreNamedJpa() {
        return classes()
                .that()
                .areAnnotatedWith(Entity.class)
                .should()
                .haveSimpleNameEndingWith("JPA")
                .because(PERSISTENCE);
    }

    static ArchRule persistenceClassesAreGroupedByEntity() {
        return noClasses()
                .should()
                .resideInAPackage("dev.asf.*.persistence")
                .because(PERSISTENCE);
    }

    static ArchRule onlyPersistenceHasJpaEntities() {
        return noClasses()
                .should()
                .beAnnotatedWith(Entity.class)
                .because(PERSISTENCE);
    }

    // ------------------------------------------------------------------------------------------------- the parts

    /** A class depends on a core of its own context in a way that only the buses may. */
    private static ArchRule inbound(String rule, java.util.function.Predicate<JavaClass> forbidden) {
        return forbid(
                "are in an inbound adapter",
                type -> true,
                rule,
                (origin, target) -> sameContext(origin, target) && core(target) != null && forbidden.test(target),
                INBOUND);
    }

    private static ArchRule forbid(
            String which,
            java.util.function.Predicate<JavaClass> origins,
            String rule,
            BiPredicate<JavaClass, JavaClass> forbidden,
            String reason) {
        return classes()
                .that(are(which, origins))
                .should(satisfy("not " + rule, (type, events) -> type.getDirectDependenciesFromSelf().stream()
                        .filter(dependency -> forbidden.test(type, dependency.getTargetClass().getBaseComponentType()))
                        .map(Dependency::getDescription)
                        .forEach(description -> events.add(SimpleConditionEvent.violated(type, description)))))
                .because(reason);
    }

    private static DescribedPredicate<JavaClass> are(
            String description, java.util.function.Predicate<JavaClass> predicate) {
        return DescribedPredicate.describe(description, predicate);
    }

    private static ArchCondition<JavaClass> satisfy(
            String description, java.util.function.BiConsumer<JavaClass, ConditionEvents> check) {
        return new ArchCondition<>(description) {
            @Override
            public void check(JavaClass type, ConditionEvents events) {
                check.accept(type, events);
            }
        };
    }

    private static void violation(ConditionEvents events, JavaClass type, String what) {
        events.add(SimpleConditionEvent.violated(type, type.getName() + " " + what));
    }

    // ---------------------------------------------------------------------------------------------- the packages

    /** The third part of {@code dev.asf.<context>}, or empty for a class from elsewhere. */
    private static String context(JavaClass type) {
        return part(type, 2);
    }

    private static String layer(JavaClass type) {
        return part(type, 3);
    }

    private static String part(JavaClass type, int index) {
        var parts = type.getPackageName().split("\\.");
        return parts.length > index && type.getPackageName().startsWith("dev.asf.") ? parts[index] : "";
    }

    private static boolean sameContext(JavaClass origin, JavaClass target) {
        return !context(target).isEmpty() && context(origin).equals(context(target));
    }

    /** The package below {@code core}, empty for the root package; null if the class is in no core. */
    private static String core(JavaClass type) {
        var matcher = CORE.matcher(type.getPackageName());
        if (!matcher.matches()) {
            return null;
        }
        return matcher.group(2) == null ? "" : matcher.group(2);
    }

    private static boolean inCore(JavaClass type, String packageName) {
        return packageName.equals(core(type));
    }

    private static boolean inCoreBelow(JavaClass type, String packageName) {
        var below = core(type);
        return below != null && (below.equals(packageName) || below.startsWith(packageName + "."));
    }

    private static boolean isInRootOfCore(JavaClass type) {
        return inCore(type, "");
    }

    private static boolean isPort(JavaClass type) {
        return inCoreBelow(type, "domain.port");
    }

    private static String useCase(JavaClass type) {
        var below = core(type);
        if (below == null || !below.startsWith("application.")) {
            return null;
        }
        return Arrays.asList(below.split("\\.")).get(1);
    }

    private static boolean isMessage(JavaClass type) {
        return type.isAssignableTo(DomainCommand.class)
                || type.isAssignableTo(DomainQuery.class)
                || core(type) != null && type.getSimpleName().matches(".+(Command|Query)");
    }

    private static boolean isHandler(JavaClass type) {
        return type.isAssignableTo(DomainCommandHandler.class)
                || type.isAssignableTo(DomainQueryHandler.class)
                || core(type) != null && type.getSimpleName().matches(".+(Command|Query)Handler");
    }

    /** The name of the message that a message or a handler belongs to. */
    private static String message(JavaClass type) {
        return type.getSimpleName().replaceAll("Handler$", "");
    }
}
