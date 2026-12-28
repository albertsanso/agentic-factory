package dev.asf.channels.core.application.decide;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Somebody with the chat account {@code account} decides a gate, for {@code role}, about the change with the digest
 * {@code digest} that their message was about. Fails with the words that say why nothing was recorded.
 */
public class DecideCommand extends DomainCommand {

    private final String account;
    private final UUID gateId;
    private final String digest;
    private final String role;
    private final boolean approve;
    private final String comment;

    public DecideCommand(String account, UUID gateId, String digest, String role, boolean approve, String comment) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.account = account;
        this.gateId = gateId;
        this.digest = digest;
        this.role = role;
        this.approve = approve;
        this.comment = comment;
    }

    public String account() {
        return account;
    }

    public UUID gateId() {
        return gateId;
    }

    public String digest() {
        return digest;
    }

    public String role() {
        return role;
    }

    public boolean approve() {
        return approve;
    }

    /** Null for an approval. */
    public String comment() {
        return comment;
    }
}
