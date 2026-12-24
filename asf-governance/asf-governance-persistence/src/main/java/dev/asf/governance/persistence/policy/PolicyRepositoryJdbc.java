package dev.asf.governance.persistence.policy;

import dev.asf.governance.api.PolicyActivated;
import dev.asf.governance.core.domain.event.PolicyActivatedEvent;
import dev.asf.governance.core.domain.model.Policy;
import dev.asf.governance.core.domain.model.PolicyActivation;
import dev.asf.governance.core.domain.model.PolicyVersion;
import dev.asf.governance.core.domain.model.PublishedPolicy;
import dev.asf.governance.core.domain.port.PolicyRepository;
import dev.asf.platform.messaging.Outbox;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** {@code governance.policy_version} and {@code policy_activation}. Plain JDBC: rows are only inserted and read. */
@Repository
public class PolicyRepositoryJdbc implements PolicyRepository {

    private static final String VERSIONS = "select version, content, risk_classes, published_at from governance.policy_version";
    private static final String ACTIVATIONS =
            "select sequence, version, previous_version, actor, activated_at, reason from governance.policy_activation";

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final Outbox outbox;

    PolicyRepositoryJdbc(JdbcClient jdbc, JsonMapper json, Outbox outbox) {
        this.jdbc = jdbc;
        this.json = json;
        this.outbox = outbox;
    }

    @Override
    @Transactional
    public void add(List<Policy> policies, Instant publishedAt) {
        for (var policy : policies) {
            jdbc.sql("""
                            insert into governance.policy_version (version, content, risk_classes, published_at)
                            values (?, ?, ?, ?)""")
                    .params(
                            policy.version().toString(),
                            json.writeValueAsString(PolicyContent.of(policy)),
                            policy.classes().isEmpty()
                                    ? null
                                    : json.writeValueAsString(RiskClassContent.of(policy)),
                            Timestamp.from(publishedAt))
                    .update();
        }
    }

    @Override
    public Optional<PublishedPolicy> find(PolicyVersion version) {
        return jdbc.sql(VERSIONS + " where version = ?")
                .param(version.toString())
                .query(this::policy)
                .optional();
    }

    @Override
    public List<PublishedPolicy> all() {
        return jdbc.sql(VERSIONS).query(this::policy).list();
    }

    @Override
    public List<PolicyActivation> activations() {
        return jdbc.sql(ACTIVATIONS + " order by sequence").query(PolicyRepositoryJdbc::activation).list();
    }

    @Override
    public Optional<PolicyActivation> latestActivation() {
        return jdbc.sql(ACTIVATIONS + " order by sequence desc limit 1")
                .query(PolicyRepositoryJdbc::activation)
                .optional();
    }

    @Override
    @Transactional
    public boolean add(PolicyActivation activation) {
        var added = jdbc.sql("""
                        insert into governance.policy_activation
                            (sequence, version, previous_version, actor, activated_at, reason)
                        values (?, ?, ?, ?, ?, ?)
                        on conflict (sequence) do nothing""")
                .params(
                        activation.sequence(),
                        activation.version().toString(),
                        activation.previous() == null ? null : activation.previous().toString(),
                        activation.actor(),
                        Timestamp.from(activation.activatedAt()),
                        activation.reason())
                .update();
        if (added == 0) {
            return false;
        }
        for (var event : activation.getEvents()) {
            if (!(event instanceof PolicyActivatedEvent activated)) {
                throw new IllegalStateException("No published form of " + event.getClass());
            }
            outbox.append(new PolicyActivated(activated.version(), activated.previous(), activated.actor()));
        }
        return true;
    }

    private PublishedPolicy policy(ResultSet row, int number) throws SQLException {
        var classes = row.getString("risk_classes");
        return new PublishedPolicy(
                json.readValue(row.getString("content"), PolicyContent.class)
                        .toPolicy(
                                PolicyVersion.parse(row.getString("version")),
                                classes == null ? null : json.readValue(classes, RiskClassContent.class)),
                row.getTimestamp("published_at").toInstant());
    }

    private static PolicyActivation activation(ResultSet row, int number) throws SQLException {
        var previous = row.getString("previous_version");
        return PolicyActivation.createExisting(
                row.getInt("sequence"),
                PolicyVersion.parse(row.getString("version")),
                previous == null ? null : PolicyVersion.parse(previous),
                row.getString("actor"),
                row.getTimestamp("activated_at").toInstant(),
                row.getString("reason"));
    }
}
