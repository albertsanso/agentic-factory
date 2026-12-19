package dev.asf.controlplane;

import dev.asf.governance.core.RiskAssessor;
import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The risk rules of the file. With a wrong or missing one the process does not start. */
@Configuration
class RiskConfiguration {

    @Bean
    RiskAssessor riskAssessor(@Value("${asf.risk-file}") String file) {
        // Not injected as a Path: Spring would read a relative one as a resource of the web application.
        return new RiskAssessor(RiskFile.read(Path.of(file)));
    }
}
