package dev.asf.architecture;

import static dev.asf.architecture.Modules.Role.ADAPTER_API;
import static dev.asf.architecture.Modules.Role.CLIENT;
import static dev.asf.architecture.Modules.Role.CORE;
import static dev.asf.architecture.Modules.Role.DBOS;
import static dev.asf.architecture.Modules.Role.MCP_SERVER;
import static dev.asf.architecture.Modules.Role.OTHER;
import static dev.asf.architecture.Modules.Role.PERSISTENCE;
import static dev.asf.architecture.Modules.Role.REST_API;

import com.tngtech.archunit.lang.ArchRule;
import dev.asf.architecture.Modules.Role;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/** Applies each rule to the classes of the modules of its role. */
class ArchitectureTest {

    private final Modules modules = Modules.under(Path.of(".."));

    @TestFactory
    Stream<DynamicTest> cores() {
        return check(
                Stream.of(CORE),
                ArchitectureRules.messagesAndHandlersLieInThePackageOfTheirUseCase(),
                ArchitectureRules.aUseCasePackageHoldsOneMessageAndItsHandler(),
                ArchitectureRules.entitiesLieInDomainModel(),
                ArchitectureRules.domainEventsLieInDomainEvent(),
                ArchitectureRules.domainPortHoldsOnlyInterfaces(),
                ArchitectureRules.interfacesOutsideDomainPortAreSealed(),
                ArchitectureRules.domainDoesNotUseApplication(),
                ArchitectureRules.theRootPackageDoesNotUseApplication(),
                ArchitectureRules.useCasesDoNotUseEachOther(),
                ArchitectureRules.aCoreDoesNotUseItsOwnApi(),
                ArchitectureRules.aCoreUsesOtherContextsOnlyThroughTheirApi());
    }

    @TestFactory
    Stream<DynamicTest> merging() {
        return check(Stream.of(Role.values()), ArchitectureRules.onlyTheLookAtAPullRequestMerges());
    }

    @TestFactory
    Stream<DynamicTest> inboundAdapters() {
        return check(
                Stream.of(REST_API, ADAPTER_API, MCP_SERVER, DBOS),
                ArchitectureRules.inboundAdaptersUseNoHandlers(),
                ArchitectureRules.inboundAdaptersUseNoPorts(),
                ArchitectureRules.inboundAdaptersUseNoDomainEvents(),
                ArchitectureRules.inboundAdaptersUseNoAggregates(),
                ArchitectureRules.inboundAdaptersUseNoDomainServices());
    }

    @TestFactory
    Stream<DynamicTest> clients() {
        return check(Stream.of(CLIENT), ArchitectureRules.clientsUseNoCore());
    }

    @TestFactory
    Stream<DynamicTest> signInOfThePortal() {
        return check(Stream.of(OTHER), ArchitectureRules.theSignInOfThePortalUsesOnlyThePlatform());
    }

    @TestFactory
    Stream<DynamicTest> persistence() {
        return check(
                Stream.of(PERSISTENCE),
                ArchitectureRules.jpaEntitiesAreNamedJpa(),
                ArchitectureRules.persistenceClassesAreGroupedByEntity());
    }

    @TestFactory
    Stream<DynamicTest> allOtherModules() {
        return check(
                Arrays.stream(Role.values()).filter(role -> role != PERSISTENCE),
                ArchitectureRules.onlyPersistenceHasJpaEntities());
    }

    private Stream<DynamicTest> check(Stream<Role> roles, ArchRule... rules) {
        var classes = modules.classesOf(roles.toArray(Role[]::new));
        return List.of(rules).stream()
                .map(rule -> DynamicTest.dynamicTest(rule.getDescription(), () -> rule.check(classes)));
    }
}
