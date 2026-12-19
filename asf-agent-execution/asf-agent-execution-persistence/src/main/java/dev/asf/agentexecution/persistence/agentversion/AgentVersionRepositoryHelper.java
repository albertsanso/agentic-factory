package dev.asf.agentexecution.persistence.agentversion;

import org.springframework.data.jpa.repository.JpaRepository;

interface AgentVersionRepositoryHelper extends JpaRepository<AgentVersionJPA, AgentVersionKey> {}
