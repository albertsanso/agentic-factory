package dev.asf.architecture;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Each rule reports the sample that breaks it: a wrong package pattern would pass for the wrong reason. */
class RulesTest {

    private static final JavaClasses SAMPLES =
            new ClassFileImporter().importPackages("dev.asf.sample", "dev.asf.other", "dev.asf.platform.portal");

    /** The rule for clients forbids any use of a core, which most of the other samples make. */
    private static final JavaClasses CLIENT_SAMPLES =
            new ClassFileImporter().importPackages("dev.asf.sample.client");

    static Stream<Arguments> violations() {
        return Stream.of(
                violation(ArchitectureRules.messagesAndHandlersLieInThePackageOfTheirUseCase(), "MisplacedCommand"),
                violation(ArchitectureRules.aUseCasePackageHoldsOneMessageAndItsHandler(), "TwoPairsCommand"),
                violation(ArchitectureRules.entitiesLieInDomainModel(), "MisplacedAggregate"),
                violation(ArchitectureRules.domainEventsLieInDomainEvent(), "MisplacedEvent"),
                violation(ArchitectureRules.domainPortHoldsOnlyInterfaces(), "ClassAmongPorts"),
                violation(ArchitectureRules.interfacesOutsideDomainPortAreSealed(), "MisplacedPort"),
                violation(ArchitectureRules.domainDoesNotUseApplication(), "DomainUsesApplication"),
                violation(ArchitectureRules.theRootPackageDoesNotUseApplication(), "RootUsesApplication"),
                violation(ArchitectureRules.useCasesDoNotUseEachOther(), "ReachingCommandHandler"),
                violation(ArchitectureRules.aCoreDoesNotUseItsOwnApi(), "UsesOwnApi"),
                violation(ArchitectureRules.aCoreUsesOtherContextsOnlyThroughTheirApi(), "UsesOtherCore"),
                violation(ArchitectureRules.inboundAdaptersUseNoHandlers(), "UsesHandler"),
                violation(ArchitectureRules.inboundAdaptersUseNoPorts(), "UsesPort"),
                violation(ArchitectureRules.inboundAdaptersUseNoDomainEvents(), "UsesEvent"),
                violation(ArchitectureRules.inboundAdaptersUseNoAggregates(), "UsesAggregate"),
                violation(ArchitectureRules.inboundAdaptersUseNoDomainServices(), "UsesDomainService"),
                violation(
                        ArchitectureRules.theSignInOfThePortalUsesOnlyThePlatform(), "PortalUsesAContext"),
                violation(ArchitectureRules.clientsUseNoCore(), "UsesCore", CLIENT_SAMPLES),
                violation(ArchitectureRules.onlyTheLookAtAPullRequestMerges(), "MergesByItself"),
                violation(ArchitectureRules.jpaEntitiesAreNamedJpa(), "MisnamedRow"),
                violation(ArchitectureRules.persistenceClassesAreGroupedByEntity(), "UngroupedJPA"),
                violation(ArchitectureRules.onlyPersistenceHasJpaEntities(), "StrayJPA"));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("violations")
    void reportsTheSample(ArchRule rule, String sample, JavaClasses samples) {
        var result = rule.evaluate(samples);
        var report = result.getFailureReport();

        assertTrue(
                report.getDetails().stream().anyMatch(detail -> detail.matches("(?s).*\\b" + sample + "\\b.*")),
                report.toString());
        // The reason, which names where the rule is described.
        assertTrue(report.toString().contains("AGENTS.md \"Architecture\""), report.toString());
    }

    @ParameterizedTest
    @MethodSource("violations")
    void doesNotReportSamplesThatBreakNoRule(ArchRule rule, String sample, JavaClasses samples) {
        for (var detail : rule.evaluate(samples).getFailureReport().getDetails()) {
            // As the class that breaks the rule, a proper sample comes first; samples that use one name it later.
            assertFalse(
                    detail.matches("(Class )?<?dev\\.asf\\.sample\\.[a-z.]*\\.(Proper\\w*|ThingKey)\\b.*"), detail);
        }
    }

    private static Arguments violation(ArchRule rule, String sample) {
        return violation(rule, sample, SAMPLES);
    }

    private static Arguments violation(ArchRule rule, String sample, JavaClasses samples) {
        return Arguments.of(rule, sample, samples);
    }
}
