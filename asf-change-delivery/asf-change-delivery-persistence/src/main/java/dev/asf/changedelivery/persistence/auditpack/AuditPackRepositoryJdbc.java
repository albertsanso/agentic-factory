package dev.asf.changedelivery.persistence.auditpack;

import dev.asf.changedelivery.core.domain.model.PackFile;
import dev.asf.changedelivery.core.domain.port.AuditPackRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Plain JDBC: a file is inserted once and read on its own. */
@Repository
public class AuditPackRepositoryJdbc implements AuditPackRepository {

    private final JdbcClient jdbc;

    AuditPackRepositoryJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void add(UUID pack, String project, int number, List<PackFile> files) {
        for (var file : files) {
            jdbc.sql("""
                            insert into change_delivery.audit_pack_file (pack, name, project, number, sha256, content)
                            values (?, ?, ?, ?, ?, ?)""")
                    .params(pack, file.name(), project, number, file.sha256(), file.content())
                    .update();
        }
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<String> names(UUID pack) {
        return jdbc.sql("select name from change_delivery.audit_pack_file where pack = ? order by name")
                .param(pack)
                .query(String.class)
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public Optional<byte[]> read(UUID pack, String name) {
        return jdbc.sql("select content from change_delivery.audit_pack_file where pack = ? and name = ?")
                .params(pack, name)
                .query((row, _) -> row.getBytes("content"))
                .optional();
    }
}
