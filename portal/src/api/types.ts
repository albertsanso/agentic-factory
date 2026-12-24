/**
 * The answers of the API, written by hand. The files in ./examples have the same fields, and PortalExamplesTest of the
 * control plane compares those with the Java records. A status is a string: a newer server may have more of them.
 */

export interface Session {
  name: string;
  role: string;
  approves: string[];
}

export interface Cost {
  usd: number;
  /** False if a model call had no known price. */
  complete: boolean;
}

export interface WorkItemSummary {
  id: string;
  repository: string;
  /** The key of its project, for good. */
  project: string;
  title: string;
  status: string;
  stage: string | null;
  blockedReason: string | null;
  requester: string;
  receivedAt: string;
  tier: number | null;
  cost: Cost | null;
}

export interface WorkItemPage {
  items: WorkItemSummary[];
  next: string | null;
}

export interface Clarification {
  stage: string;
  kind: string;
  question: string;
  answer: string;
}

export interface Stage {
  stage: string;
  state: string;
  approvers: { role: string; fromTier: number }[];
  /** Whether it carries out the tasks of the plan that the stage before it writes. */
  runsTasks: boolean;
}

export interface WorkItem {
  id: string;
  repository: string;
  project: string;
  description: string;
  status: string;
  stage: string | null;
  blockedReason: string | null;
  workflow: string;
  delivering: boolean;
  inReview: boolean;
  /** The one that is reviewed, for work of the kind REVIEW. */
  pullRequest: { number: number; url: string } | null;
  requester: string;
  receivedAt: string;
  kind: string;
  reworkRounds: number;
  clarifications: Clarification[];
  actions: string[];
  stages: Stage[];
}

export interface OpenGate {
  id: string;
  workItemId: string;
  repository: string;
  project: string;
  description: string;
  stage: string;
  /** SPECIFICATION or CHANGE. */
  subject: string;
  tier: number;
  missingRoles: string[];
  waitingSince: string;
}

export interface RiskReason {
  rule: string;
  tier: number;
  files: string[];
  detail: string | null;
}

export interface GateDecision {
  role: string;
  approver: string;
  decision: string;
  comment: string | null;
  change: string;
  decidedAt: string;
}

export interface Evidence {
  check: string;
  mark: string;
  subject: string | null;
  agentRole: string | null;
  detail: string | null;
}

export interface Gate {
  id: string;
  workItemId: string;
  project: string;
  stage: string;
  status: string;
  tier: number;
  /** Null for an assessment from before policies had versions. */
  policyVersion: string | null;
  requiredRoles: string[];
  missingRoles: string[];
  /** SPECIFICATION or CHANGE. */
  subject: string;
  /** The digest of either, which a decision names. */
  change: string;
  openedAt: string;
  reasons: RiskReason[];
  evidence: Evidence[];
  decisions: GateDecision[];
  authors: string[];
  decidable: { roles: string[]; reason: string | null };
}

export interface Criterion {
  id: string;
  text: string;
}

export interface CriterionCoverage {
  id: string;
  state: string;
  tests: string[];
  reason: string;
}

export interface Coverage {
  agentRole: string;
  criteria: CriterionCoverage[];
}

/** One version, written by an agent. {@code coverage} is null until it was approved and tested. */
export interface Specification {
  version: number;
  stage: string;
  agentRole: string;
  runId: string;
  createdAt: string;
  change: string;
  summary: string;
  criteria: Criterion[];
  assumptions: string[];
  outOfScope: string[];
  designNotes: string;
  approvedBy: string | null;
  approvedAt: string | null;
  coverage: Coverage | null;
}

interface UsageFigures {
  calls: number;
  inputTokens: number;
  cacheWriteTokens: number;
  cacheReadTokens: number;
  outputTokens: number;
  costUsd: number;
  costComplete: boolean;
  models: string[];
}

export interface Run extends UsageFigures {
  runId: string;
  stage: string;
  agentRole: string;
  agentVersion: string;
  status: string;
  attempts: number;
  /** The task of a plan that it worked on, or null. */
  task: string | null;
}

/** One task of the plan that the work was split into, in its order. */
export interface Task {
  id: string;
  title: string;
  state: string;
  dependsOn: string[];
  criteria: string[];
  /** Null unless it is blocked. */
  reason: string | null;
  runs: string[];
}

export interface Usage {
  total: UsageFigures;
  agents: { role: string; version: string }[];
  runs: Run[];
}

export interface Budget {
  workItemBudgetUsd: number;
  runBudgetUsd: number;
  costUsd: number;
  costComplete: boolean;
  leftUsd: number;
}

export interface Risk {
  tier: number;
  /** Null for an assessment from before policies had versions. */
  policyVersion: string | null;
  /** That of the project at that time, or null if it had none. */
  riskClass: string | null;
  reasons: RiskReason[];
  assessedAt: string;
}

export interface Report {
  stage: string;
  role: string;
  writtenBy: string;
  text: string;
  findings: {
    severity: string;
    category: string;
    path: string | null;
    line: number;
    problem: string;
    consequence: string | null;
  }[];
}

export interface Verification {
  id: string;
  stage: string;
  status: string;
  requestedAt: string;
  finishedAt: string | null;
  reason: string | null;
  criteria: { name: string; required: string; measured: string | null; met: boolean }[];
  findings: {
    severity: string;
    check: string;
    rule: string | null;
    path: string | null;
    line: number;
    problem: string;
    consequence: string | null;
    fingerprint: string | null;
    acceptedBy: string | null;
    acceptanceReason: string | null;
  }[];
  vulnerabilityData: string | null;
}

export interface PullRequest {
  status: string;
  number: number | null;
  url: string | null;
  branch: string;
  commit: string | null;
  reason: string | null;
  mergeCommit: string | null;
  checkedAt: string | null;
  feedback: { kinds: string[]; at: string; summary: string; countsAsRound: boolean }[];
}

export interface Review {
  status: string;
  repository: string;
  pullRequest: number;
  pullRequestUrl: string;
  commit: string | null;
  reviewUrl: string | null;
  reason: string | null;
  findings: {
    id: number;
    agent: string;
    severity: string;
    category: string;
    path: string | null;
    line: number;
    problem: string;
    consequence: string | null;
    state: string;
  }[];
}

/** The change as raw bytes in any encoding, with the commit it applies to and the digest that names it. */
export interface Change {
  bytes: Uint8Array;
  digest: string | null;
  baseCommit: string | null;
}

/** What is wrong with the settings of a project. {@code step} is basics, template or people. */
export interface SetupProblem {
  step: string;
  message: string;
}

export interface ProjectChecks {
  problems: SetupProblem[];
  /** They keep nobody from saving. */
  warnings: SetupProblem[];
}

export interface Project {
  key: string;
  revision: number;
  name: string;
  riskClass: string;
  workflow: string;
  newerWorkflow: string | null;
  repositories: string[];
  members: string[];
  /** Who approves for each role. */
  approvers: Record<string, string[]>;
  /** The roles that the project asks for in addition, each with its lowest tier. */
  approvals: Record<string, number>;
  /** Every role that a change can need, whoever asks for it. */
  required: Record<string, number>;
  workItemBudgetUsd: number | null;
  runBudgetUsd: number | null;
  /** What keeps some work from being approved by now. */
  lacks: SetupProblem[];
  warnings: SetupProblem[];
}

export interface Projects {
  projects: Project[];
  /** Null for those who set up no projects. */
  setup: {
    /** Null if they cannot be asked for at the moment. */
    repositoriesWithoutProject: string[] | null;
    drafts: string[];
  } | null;
}

/** {@code content} is what the setup of the portal stored, and only it reads it. */
export interface ProjectDraft {
  key: string;
  content: unknown;
  changedBy: string;
  changedAt: string;
}

export interface Person {
  name: string;
  approverRoles: string[];
}

export interface RiskClass {
  name: string;
  approvals: Record<string, number>;
  specification: boolean;
  checks: string[];
}

export interface TemplateStage {
  id: string;
  agent: string;
  gate: Record<string, number> | null;
  checks: string[];
  minCoverage: number | null;
}

export interface WorkflowTemplate {
  workflow: string;
  title: string | null;
  use: string | null;
  stages: TemplateStage[];
  checks: string[];
  specification: boolean;
  /** Those of the version, the policy and the risk class together. */
  approvals: Record<string, number>;
  /** The lowest tier from which people approve a change, or null if they never do. */
  approvalFrom: number | null;
  choosable: boolean;
  reasons: string[];
}

export interface WorkflowTemplates {
  policy: string;
  riskClasses: RiskClass[];
  policiesWithClasses: string[];
  templates: WorkflowTemplate[];
}
