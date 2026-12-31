package dev.asf.workmanagement.persistence.campaign;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Outbox;
import dev.asf.workmanagement.core.domain.model.ApprovedBrief;
import dev.asf.workmanagement.core.domain.model.Brief;
import dev.asf.workmanagement.core.domain.model.Campaign;
import dev.asf.workmanagement.core.domain.model.CampaignLimits;
import dev.asf.workmanagement.core.domain.model.CampaignMember;
import dev.asf.workmanagement.core.domain.model.CampaignStatus;
import dev.asf.workmanagement.core.domain.model.RepositorySearchState;
import dev.asf.workmanagement.core.domain.model.SearchCriterion;
import dev.asf.workmanagement.core.domain.model.SearchMatch;
import dev.asf.workmanagement.core.domain.model.SearchState;
import dev.asf.workmanagement.core.domain.model.StopCause;
import dev.asf.workmanagement.core.domain.port.CampaignRepository;
import dev.asf.workmanagement.persistence.workitem.WorkItemRepositoryJpa;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** {@code work_management.campaign} and what belongs to it. Plain JDBC, under one advisory lock for all campaigns. */
@Repository
public class CampaignRepositoryJdbc implements CampaignRepository {

    private static final TypeReference<List<SearchMatch>> MATCHES = new TypeReference<>() {};

    private final JdbcClient jdbc;
    private final Outbox outbox;
    private final JsonMapper json;

    CampaignRepositoryJdbc(JdbcClient jdbc, Outbox outbox, JsonMapper json) {
        this.jdbc = jdbc;
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    @Transactional
    public <T> T locked(Supplier<T> work) {
        jdbc.sql("select 1 from (select pg_advisory_xact_lock(hashtextextended('asf.campaigns', 0))) as locked")
                .query(Integer.class)
                .single();
        return work.get();
    }

    @Override
    @Transactional
    public void save(Campaign campaign) {
        var brief = campaign.brief();
        var criterion = campaign.criterion();
        String kind;
        String name;
        String ecosystem = null;
        String version = null;
        String[] paths = null;
        switch (criterion) {
            case SearchCriterion.Advisory advisory -> {
                kind = "ADVISORY";
                name = advisory.id();
            }
            case SearchCriterion.Dependency dependency -> {
                kind = "DEPENDENCY";
                name = dependency.name();
                ecosystem = dependency.ecosystem();
                version = dependency.version();
            }
            case SearchCriterion.Text text -> {
                kind = "TEXT";
                name = text.text();
                paths = text.paths().toArray(String[]::new);
            }
        }
        jdbc.sql("""
                        insert into work_management.campaign
                            (id, title, instructions, urgent_reason, criterion_kind, criterion_name,
                             criterion_ecosystem, criterion_version, criterion_paths, criterion_revision,
                             max_open_per_project, max_open, max_failed_percent, budget_usd, status, revision,
                             created_by, created_at, started_by, started_at, stop_cause, stop_reason)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                        on conflict (id) do update
                        set title = excluded.title, instructions = excluded.instructions,
                            urgent_reason = excluded.urgent_reason, criterion_kind = excluded.criterion_kind,
                            criterion_name = excluded.criterion_name,
                            criterion_ecosystem = excluded.criterion_ecosystem,
                            criterion_version = excluded.criterion_version, criterion_paths = excluded.criterion_paths,
                            criterion_revision = excluded.criterion_revision,
                            max_open_per_project = excluded.max_open_per_project, max_open = excluded.max_open,
                            max_failed_percent = excluded.max_failed_percent, budget_usd = excluded.budget_usd,
                            status = excluded.status, revision = excluded.revision, started_by = excluded.started_by,
                            started_at = excluded.started_at, stop_cause = excluded.stop_cause,
                            stop_reason = excluded.stop_reason""")
                .params(
                        campaign.id(), brief.title(), brief.instructions(), campaign.urgentReason(), kind, name,
                        ecosystem, version, paths, campaign.criterionRevision(),
                        campaign.limits().maxOpenPerProject(), campaign.limits().maxOpen(),
                        campaign.limits().maxFailedPercent(), campaign.budgetUsd(), campaign.status().name(),
                        campaign.revision(), campaign.createdBy(), time(campaign.createdAt()), campaign.startedBy(),
                        time(campaign.startedAt()),
                        campaign.stopCause() == null ? null : campaign.stopCause().name(), campaign.stopReason())
                .update();
        jdbc.sql("delete from work_management.campaign_criterion where campaign = ?").param(campaign.id()).update();
        for (int i = 0; i < brief.criteria().size(); i++) {
            var one = brief.criteria().get(i);
            jdbc.sql("insert into work_management.campaign_criterion (campaign, position, criterion_id, text) "
                            + "values (?, ?, ?, ?)")
                    .params(campaign.id(), i, one.id(), one.text())
                    .update();
        }
        jdbc.sql("delete from work_management.campaign_repository where campaign = ?").param(campaign.id()).update();
        var members = campaign.repositories();
        for (int i = 0; i < members.size(); i++) {
            save(campaign.id(), i, members.get(i));
        }
        campaign.getEvents().stream().map(WorkItemRepositoryJpa::published).forEach(outbox::append);
    }

    private void save(UUID campaign, int position, CampaignMember member) {
        var search = member.search();
        jdbc.sql("""
                        insert into work_management.campaign_repository
                            (campaign, position, name, delivers, search_state, search_reason, matches, more,
                             vulnerability_data, search_attempts, claimed_until, chosen, pilot, by_hand, left_out,
                             excused, work_item_id, waiting_reason)
                        values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""")
                .params(
                        campaign, position, member.name(), member.delivers(), search.state().name(), search.reason(),
                        json.writeValueAsString(search.matches()), search.more(), search.vulnerabilityData(),
                        search.attempts(), time(search.claimedUntil()), member.chosen(), member.pilot(),
                        member.byHand(), member.leftOut(), member.excused(),
                        member.workItem() == null ? null : member.workItem().value(), member.waitingReason())
                .update();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<Campaign> find(UUID id) {
        return jdbc.sql("select * from work_management.campaign where id = ?")
                .param(id)
                .query((row, _) -> campaign(row))
                .optional();
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<Campaign> findAll() {
        return jdbc.sql("select * from work_management.campaign order by created_at desc, id")
                .query((row, _) -> campaign(row))
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ApprovedBrief> findApproved(UUID id) {
        return find(id)
                .filter(campaign -> campaign.startedBy() != null)
                .map(campaign ->
                        new ApprovedBrief(campaign.brief(), campaign.startedBy(), campaign.startedAt()));
    }

    private Campaign campaign(ResultSet row) throws SQLException {
        var id = row.getObject("id", UUID.class);
        var criteria = jdbc.sql("select criterion_id, text from work_management.campaign_criterion "
                        + "where campaign = ? order by position")
                .param(id)
                .query((criterion, _) -> new Brief.Criterion(criterion.getString(1), criterion.getString(2)))
                .list();
        var members = jdbc.sql("select * from work_management.campaign_repository where campaign = ? order by position")
                .param(id)
                .query((member, _) -> member(member))
                .list();
        var cause = row.getString("stop_cause");
        return Campaign.createExisting(
                id,
                new Brief(row.getString("title"), row.getString("instructions"), criteria),
                criterion(row),
                row.getInt("criterion_revision"),
                new CampaignLimits(
                        row.getInt("max_open_per_project"),
                        row.getInt("max_open"),
                        row.getInt("max_failed_percent")),
                row.getBigDecimal("budget_usd"),
                row.getString("urgent_reason"),
                CampaignStatus.valueOf(row.getString("status")),
                row.getLong("revision"),
                row.getString("created_by"),
                instant(row, "created_at"),
                row.getString("started_by"),
                instant(row, "started_at"),
                cause == null ? null : StopCause.valueOf(cause),
                row.getString("stop_reason"),
                members);
    }

    private static SearchCriterion criterion(ResultSet row) throws SQLException {
        var name = row.getString("criterion_name");
        return switch (row.getString("criterion_kind")) {
            case "ADVISORY" -> new SearchCriterion.Advisory(name);
            case "DEPENDENCY" -> new SearchCriterion.Dependency(
                    row.getString("criterion_ecosystem"), name, row.getString("criterion_version"));
            default -> {
                Array paths = row.getArray("criterion_paths");
                yield new SearchCriterion.Text(
                        name, paths == null ? List.of() : Arrays.asList((String[]) paths.getArray()));
            }
        };
    }

    private CampaignMember member(ResultSet row) throws SQLException {
        var workItem = row.getObject("work_item_id", UUID.class);
        return new CampaignMember(
                row.getString("name"),
                row.getBoolean("delivers"),
                new RepositorySearchState(
                        SearchState.valueOf(row.getString("search_state")),
                        row.getString("search_reason"),
                        json.readValue(row.getString("matches"), MATCHES),
                        row.getBoolean("more"),
                        row.getString("vulnerability_data"),
                        row.getInt("search_attempts"),
                        instant(row, "claimed_until")),
                row.getBoolean("chosen"),
                row.getBoolean("pilot"),
                row.getBoolean("by_hand"),
                row.getBoolean("left_out"),
                row.getBoolean("excused"),
                workItem == null ? null : new WorkItemId(workItem),
                row.getString("waiting_reason"));
    }

    private static OffsetDateTime time(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet row, String column) throws SQLException {
        var value = row.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
