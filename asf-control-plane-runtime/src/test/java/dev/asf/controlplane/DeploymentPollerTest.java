package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.changedelivery.core.application.checkdeployments.CheckDeploymentsCommand;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.command.DomainCommand;
import org.albertsanso.commons.command.DomainCommandResponse;
import org.junit.jupiter.api.Test;

class DeploymentPollerTest {

    @Test
    void aRepositoryThatFailsDoesNotHoldUpTheOthers() {
        var checked = new ArrayList<String>();
        var commands = (CommandBus) java.lang.reflect.Proxy.newProxyInstance(
                CommandBus.class.getClassLoader(), new Class<?>[] {CommandBus.class}, (_, _, arguments) -> {
                    var command = (CheckDeploymentsCommand) (DomainCommand) arguments[0];
                    checked.add(command.repository());
                    if (command.repository().equals("broken")) {
                        throw new IllegalStateException("The platform does not answer");
                    }
                    return DomainCommandResponse.successResponse(command.repository());
                });
        var lease = new Lease(null) {
            @Override
            public boolean hold(String name, Duration duration) {
                return true;
            }
        };

        new DeploymentPoller(commands, List.of("broken", "api"), lease, Duration.ofSeconds(30)).poll();

        assertThat(checked).containsExactly("broken", "api");
    }
}
