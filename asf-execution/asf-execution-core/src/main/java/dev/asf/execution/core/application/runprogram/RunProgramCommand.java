package dev.asf.execution.core.application.runprogram;

import dev.asf.execution.core.domain.model.Program;
import dev.asf.execution.core.domain.model.ProgramResult;
import dev.asf.execution.core.domain.model.SandboxKey;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with {@link ProgramResult}. */
public class RunProgramCommand extends DomainCommand {

    private final SandboxKey key;
    private final Program program;

    public RunProgramCommand(SandboxKey key, Program program) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.key = key;
        this.program = program;
    }

    public SandboxKey key() {
        return key;
    }

    public Program program() {
        return program;
    }
}
