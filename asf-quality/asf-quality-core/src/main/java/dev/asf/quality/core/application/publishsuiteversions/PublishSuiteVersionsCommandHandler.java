package dev.asf.quality.core.application.publishsuiteversions;

import dev.asf.quality.core.domain.model.Suite;
import dev.asf.quality.core.domain.port.SuiteVersions;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class PublishSuiteVersionsCommandHandler extends DomainCommandHandler<PublishSuiteVersionsCommand> {

    private final SuiteVersions versions;

    public PublishSuiteVersionsCommandHandler(SuiteVersions versions) {
        this.versions = versions;
    }

    @Override
    public DomainCommandResponse handle(PublishSuiteVersionsCommand command) {
        var unpublished = new ArrayList<Suite>();
        for (var suite : command.suites()) {
            var published = versions.hash(suite.role(), suite.name(), suite.version());
            if (published.isEmpty()) {
                unpublished.add(suite);
            } else if (!published.get().equals(suite.hash())) {
                return DomainCommandResponse.failResponse(
                        "The suite %s is published with other content. A change needs a new version.".formatted(suite));
            }
        }
        unpublished.forEach(suite -> versions.add(suite.role(), suite.name(), suite.version(), suite.hash()));
        return DomainCommandResponse.successResponse(unpublished.size());
    }
}
