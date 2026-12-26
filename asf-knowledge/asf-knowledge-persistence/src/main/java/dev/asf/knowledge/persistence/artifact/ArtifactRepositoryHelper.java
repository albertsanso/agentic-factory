package dev.asf.knowledge.persistence.artifact;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface ArtifactRepositoryHelper extends JpaRepository<ArtifactJPA, UUID> {

    /** Inserts nothing, and returns 0, if the id or the version of the work item, stage and type is taken. */
    @Modifying
    @Query(nativeQuery = true, value = """
            insert into knowledge.artifact
                (id, work_item_id, stage, type, version, run_id, attempt, schema_version, sha256, size, attributes)
            values (:id, :workItemId, :stage, :type, :version, :runId, :attempt, :schemaVersion, :sha256, :size,
                :attributes)
            on conflict do nothing""")
    int insertIfFree(
            UUID id,
            UUID workItemId,
            String stage,
            String type,
            int version,
            UUID runId,
            int attempt,
            String schemaVersion,
            String sha256,
            long size,
            String attributes);

    @Query(nativeQuery = true, value = """
            select coalesce(max(version), 0) from knowledge.artifact
            where work_item_id = :workItemId and stage = :stage and type = :type""")
    int latestVersion(UUID workItemId, String stage, String type);

    Optional<ArtifactJPA> findFirstByWorkItemIdAndTypeOrderBySeqDesc(UUID workItemId, String type);

    @Query(nativeQuery = true, value = """
            select a.* from knowledge.artifact a
            where a.work_item_id = :workItemId and a.type in (:types)
              and a.seq = (select max(b.seq) from knowledge.artifact b
                           where b.work_item_id = a.work_item_id and b.type in (:types) and b.stage = a.stage)
            order by a.seq""")
    List<ArtifactJPA> findLatestPerStage(UUID workItemId, List<String> types);

    List<ArtifactJPA> findByWorkItemIdAndTypeInOrderBySeq(UUID workItemId, List<String> types);

    List<ArtifactJPA> findByRunIdOrderBySeq(UUID runId);

    List<ArtifactJPA> findByWorkItemIdAndStageAndTypeOrderByVersion(UUID workItemId, String stage, String type);
}
