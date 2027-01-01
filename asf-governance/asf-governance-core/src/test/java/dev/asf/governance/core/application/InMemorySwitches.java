package dev.asf.governance.core.application;

import dev.asf.governance.core.domain.model.AutomaticMergeSwitch;
import dev.asf.governance.core.domain.port.AutomaticMergeSwitchRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class InMemorySwitches implements AutomaticMergeSwitchRepository {

    public final List<AutomaticMergeSwitch> changes = new ArrayList<>();
    public boolean unreadable;

    @Override
    public Optional<AutomaticMergeSwitch> latest() {
        if (unreadable) {
            throw new IllegalStateException("The database is gone");
        }
        return changes.isEmpty() ? Optional.empty() : Optional.of(changes.getLast());
    }

    @Override
    public boolean add(AutomaticMergeSwitch change) {
        if (change.sequence() != changes.size() + 1) {
            return false;
        }
        changes.add(change);
        return true;
    }
}
