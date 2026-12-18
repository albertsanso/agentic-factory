package dev.asf.knowledge.persistence.artifact;

import dev.asf.knowledge.core.domain.port.ArtifactContent;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Keeps content in PostgreSQL, in the transaction of the caller. */
@Component
class ArtifactContentJdbc implements ArtifactContent {

    private final JdbcClient jdbc;

    ArtifactContentJdbc(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void put(String sha256, byte[] content) {
        jdbc.sql("insert into knowledge.artifact_content (sha256, content) values (?, ?) on conflict do nothing")
                .params(sha256, content)
                .update();
    }

    @Override
    public Optional<byte[]> get(String sha256) {
        return jdbc.sql("select content from knowledge.artifact_content where sha256 = ?")
                .param(sha256)
                .query(byte[].class)
                .optional();
    }
}
