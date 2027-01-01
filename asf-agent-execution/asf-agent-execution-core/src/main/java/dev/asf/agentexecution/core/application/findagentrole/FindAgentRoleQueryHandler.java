package dev.asf.agentexecution.core.application.findagentrole;

import dev.asf.agentexecution.core.domain.port.ReviewedChanges;
import dev.asf.agentexecution.core.AgentDefinitionCheck;
import dev.asf.agentexecution.core.CanaryRule;
import dev.asf.agentexecution.core.ExternalToolOffers;
import dev.asf.agentexecution.core.ReleaseRule;
import dev.asf.agentexecution.core.ReleaseRule.Answer;
import dev.asf.agentexecution.core.RoleDetails;
import dev.asf.agentexecution.core.RoleDetails.Action;
import dev.asf.agentexecution.core.RoleDetails.Actions;
import dev.asf.agentexecution.core.RoleDetails.Choices;
import dev.asf.agentexecution.core.ToolScope;
import dev.asf.agentexecution.core.VersionScores;
import dev.asf.agentexecution.core.VersionSettings;
import dev.asf.agentexecution.core.domain.model.PublishedVersion;
import dev.asf.agentexecution.core.domain.model.VersionApproval;
import dev.asf.agentexecution.core.domain.port.AgentCanaries;
import dev.asf.agentexecution.core.domain.port.Operators;
import dev.asf.agentexecution.core.domain.port.PublishedVersions;
import dev.asf.agentexecution.core.domain.port.ReleasedVersions;
import dev.asf.quality.api.AgentEvaluations;
import dev.asf.toolgateway.api.ToolCatalogue;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** What a person may do comes from the rules that the actions themselves ask, so that the two cannot disagree. */
public class FindAgentRoleQueryHandler extends DomainQueryHandler<FindAgentRoleQuery, RoleDetails> {

    private final PublishedVersions versions;
    private final ReleasedVersions releases;
    private final AgentCanaries canaries;
    private final AgentEvaluations evaluations;
    private final ReleaseRule releaseRule;
    private final CanaryRule canaryRule;
    private final Operators operators;
    private final Set<String> pricedModels;
    private final ExternalToolOffers offers;
    private final ReviewedChanges reviews;

    public FindAgentRoleQueryHandler(
            PublishedVersions versions,
            ReleasedVersions releases,
            AgentCanaries canaries,
            AgentEvaluations evaluations,
            Operators operators,
            Set<String> pricedModels,
            ExternalToolOffers offers,
            ReviewedChanges reviews) {
        this.reviews = reviews;
        this.offers = offers;
        this.versions = versions;
        this.releases = releases;
        this.canaries = canaries;
        this.evaluations = evaluations;
        this.releaseRule = new ReleaseRule(versions, releases, evaluations);
        this.canaryRule = new CanaryRule(canaries, releaseRule);
        this.operators = operators;
        this.pricedModels = Set.copyOf(pricedModels);
    }

    @Override
    public DomainQueryResponse<RoleDetails> handle(FindAgentRoleQuery query) {
        var role = query.role();
        var ofRole = versions.ofRole(role);
        if (ofRole.isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        var released = releases.latest(role).map(release -> release.version().toString()).orElse(null);
        var decides = operators.isOperator(query.user());
        var scores = new VersionScores(evaluations);
        var reviewed = reviews.of(role);
        return DomainQueryResponse.sucessResponse(new RoleDetails(
                role,
                released,
                canaries.running(role).map(canary -> canary.version().toString()).orElse(null),
                evaluations.score(role, ofRole.getFirst().version().number().toString()).hasSuite(),
                decides,
                ofRole.stream()
                        .map(published -> new RoleDetails.Version(
                                VersionSettings.of(published),
                                scores.of(role, published.version().number().toString()),
                                additionalTools(published, ofRole),
                                decides ? actions(published, released, query.user()) : null,
                                withheld(published),
                                reviewed.get(published.version().number())))
                        .toList(),
                new Choices(
                        pricedModels.stream().sorted().toList(),
                        AgentDefinitionCheck.EFFORTS,
                        Stream.concat(
                                        ToolCatalogue.ARGUMENTS.keySet().stream().sorted(),
                                        offers.servers().toolNames().stream())
                                .toList(),
                        offers.of(List.copyOf(offers.servers().toolNames()), List.of()).stream()
                                .map(offer -> new RoleDetails.ExternalChoice(
                                        offer.name(), offers.description(offer.name()), offer.withheld()))
                                .toList())));
    }

    private List<RoleDetails.WithheldTool> withheld(PublishedVersion published) {
        return offers.of(published.version().tools(), published.version().rules()).stream()
                .filter(offer -> offer.withheld() != null)
                .map(offer -> new RoleDetails.WithheldTool(offer.name(), offer.withheld()))
                .toList();
    }

    private static List<String> additionalTools(PublishedVersion published, List<PublishedVersion> ofRole) {
        if (published.approval() == VersionApproval.NOT_NEEDED) {
            return List.of();
        }
        var others = ofRole.stream().filter(other -> other != published).toList();
        return ToolScope.additional(published.version().tools(), published.base(), others);
    }

    private Actions actions(PublishedVersion published, String released, String user) {
        var role = published.version().role();
        var number = published.version().number().toString();
        var needsApproval = published.approval() != VersionApproval.NOT_NEEDED;
        return new Actions(
                action(evaluations.whyNotEvaluated(role, number)),
                action(canaryRule.check(role, number, null)),
                // It could be released again, which would change nothing.
                number.equals(released)
                        ? action(Optional.of(CanaryRule.released(role, number)))
                        : action(releaseRule.check(role, number, null)),
                needsApproval ? action(published.whyNotApproved(user)) : null,
                needsApproval ? decline(published.whyNotDeclined()) : null);
    }

    private static Action action(Optional<String> refusal) {
        return new Action(refusal.isEmpty(), false, refusal.orElse(null));
    }

    /** It always needs a reason. */
    private static Action decline(Optional<String> refusal) {
        return new Action(refusal.isEmpty(), refusal.isEmpty(), refusal.orElse(null));
    }

    private static Action action(Answer answer) {
        return switch (answer) {
            case Answer.Allowed _ -> new Action(true, false, null);
            case Answer.ReasonNeeded _ -> new Action(true, true, null);
            case Answer.Refused(var reason) -> new Action(false, false, reason);
        };
    }
}
