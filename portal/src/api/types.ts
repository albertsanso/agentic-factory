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

/** Open work whose words say that it asks for the same as an intent. */
export interface SimilarWork {
  id: string;
  title: string;
  status: string;
  stage: string | null;
  requester: string;
  receivedAt: string;
}

/** How much open work is in one place, by what happens to it. */
export interface StageCount {
  /** NOT_STARTED, STAGE, DELIVERY or REVIEW. */
  place: string;
  /** Null unless the place is a stage. */
  stage: string | null;
  working: number;
  waiting: number;
  blocked: number;
  paused: number;
}

export interface BlockedWork {
  id: string;
  title: string;
  project: string;
  repository: string;
  stage: string | null;
  reason: string | null;
  actions: string[];
  since: string;
  /** False if it is not known when it was blocked: {@code since} is then when its intent arrived. */
  exact: boolean;
}

export interface ActiveIteration {
  project: string;
  number: number;
  goal: string;
  endsAt: string;
  committed: number;
  finished: number;
}

export interface Overview {
  open: number;
  /** How many wait at a gate, whoever may decide it. */
  awaitingDecision: number;
  stages: StageCount[];
  /** What the reader can answer or retry: how many, and those that wait the longest. */
  blocked: { count: number; items: BlockedWork[] };
  iterations: ActiveIteration[];
  /** Those that run or are stopped, for who sees every project; empty for the others. */
  campaigns: CampaignSummary[];
  /** Changes that the factory merged and the reader can review, the longest waiting first. */
  reviews: { id: string; title: string; project: string; repository: string; since: string }[];
  /** Null while it runs, and for those who see only some projects. */
  automaticMergingStopped: { actor: string; since: string } | null;
}

/** Whether all automatic merging is stopped; who did it, when and why is null for those who may not know. */
export interface AutomaticMerging {
  stopped: boolean;
  actor: string | null;
  at: string | null;
  reason: string | null;
}

/** The review of a change that the factory merged. {@code state} is NOT_DRAWN, WAITING, PASSED or DEFECT. */
export interface MergeSample {
  workItemId: string;
  project: string;
  mergeCommit: string;
  mergedAt: string;
  state: string;
  decidedBy: string | null;
  decidedAt: string | null;
  description: string | null;
  decidable: boolean;
  reason: string | null;
}

/** Compared with the period before. Without a {@code verdict} (BETTER, WORSE or EQUAL) there is a {@code reason}. */
export interface FigureChange {
  previous: number | null;
  verdict: string | null;
  /** NO_DATA, NO_PREVIOUS_DATA or LOWER_BOUND. */
  reason: string | null;
}

export interface DeliveryFigures {
  days: number;
  from: string;
  until: string;
  leadTime: { count: number; medianSeconds: number | null; change: FigureChange };
  /** Of the work items that first reached production in the period. */
  timeToProduction: { count: number; medianSeconds: number | null; change: FigureChange };
  /** {@code share} is from 0 to 1; {@code unknown} ones are left out. */
  acceptance: {
    count: number;
    accepted: number;
    unknown: number;
    notReviewed: number;
    share: number | null;
    change: FigureChange;
  };
  cost: {
    count: number;
    averageUsd: number | null;
    complete: boolean;
    cameToNothing: { count: number; cost: Cost };
    change: FigureChange;
  };
}

/** Only what belongs to the figure has a value. */
export interface FigureItem {
  id: string;
  title: string;
  project: string;
  repository: string;
  pullRequest: string | null;
  receivedAt: string;
  endedAt: string;
  leadTimeSeconds: number | null;
  accepted: boolean | null;
  reasons: string[];
  cost: Cost | null;
}

export interface FigureWork {
  figure: string;
  days: number;
  from: string;
  until: string;
  items: FigureItem[];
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
  /** The piece of a requirement of its project that it implements, or null. */
  requirement: ImplementedRequirement | null;
  /** Why it could not wait for the next iteration, in the words of its requester, or null. */
  urgentReason: string | null;
  /** The campaign that it belongs to, or null. */
  campaign: { id: string; title: string } | null;
  /** The issue that asked for the work, or null. */
  issue: { number: number; url: string } | null;
}

export interface CampaignSummary {
  id: string;
  title: string;
  status: string;
  /** Why it starts nothing more, for a stopped one. */
  stopCause: string | null;
  createdAt: string;
  done: number;
  open: number;
  failed: number;
  waiting: number;
}

export interface CampaignSearch {
  /** advisory, dependency or text. */
  kind: string;
  id: string | null;
  ecosystem: string | null;
  name: string | null;
  version: string | null;
  text: string | null;
  paths: string[] | null;
}

export interface CampaignLimits {
  maxOpenPerProject: number;
  maxOpen: number;
  maxFailedPercent: number;
}

export interface CampaignRepository {
  name: string;
  delivers: boolean;
  project: string;
  /** WAITING, FOUND, NOT_FOUND or UNKNOWN. */
  search: string;
  searchReason: string | null;
  matches: { path: string; name: string; version: string }[];
  moreMatches: boolean;
  vulnerabilityData: string | null;
  chosen: boolean;
  pilot: boolean;
  addedByHand: boolean;
  excused: boolean;
  /** Where its work stands; null for one that is not chosen. */
  state: string | null;
  ownSpecification: boolean;
  workItemId: string | null;
  waitingReason: string | null;
  blockedReason: string | null;
  pullRequest: { number: number; url: string } | null;
}

export interface Campaign extends CampaignSummary {
  stopReason: string | null;
  /** What a change names, so that it is refused if somebody else changed the campaign meanwhile. */
  revision: number;
  instructions: string;
  criteria: Criterion[];
  search: CampaignSearch;
  limits: CampaignLimits;
  budgetUsd: number | null;
  urgentReason: string | null;
  createdBy: string;
  startedBy: string | null;
  startedAt: string | null;
  costUsd: number;
  costComplete: boolean;
  failedCounted: number;
  endedCounted: number;
  pilotOver: boolean;
  projectsRequiringReason: string[];
  repositories: CampaignRepository[];
}

export interface ImplementedRequirement {
  number: number;
  version: number;
  slice: string;
  criteria: string[];
  /** The one that started it, or null. */
  iteration: number | null;
}

export interface RequirementSummary {
  number: number;
  /** epic, feature or story. */
  level: string;
  parent: number | null;
  title: string;
  /** From 1, which comes first. */
  priority: number | null;
  owner: string;
  version: number;
  repository: string | null;
  /** The number of work items, or null while nobody has split it. */
  estimate: number | null;
  status: string;
  criteria: number;
  covered: number;
}

/** In the order of the backlog. {@code reason} says why the project has none. */
export interface Backlog {
  requirements: RequirementSummary[];
  writable: boolean;
  reason: string | null;
}

/** A work item to be. */
export interface Slice {
  id: string;
  title: string;
  text: string;
  criteria: string[];
  dependsOn: string[];
}

export interface RequirementVersion {
  number: number;
  title: string;
  description: string;
  repository: string | null;
  dependsOn: number[];
  criteria: Criterion[];
  /** {@code author} is null if an agent made it. */
  split: { author: string | null; slices: Slice[] } | null;
  author: string;
  writtenAt: string;
}

export interface RequirementWork {
  id: string;
  title: string;
  version: number;
  slice: string;
  criteria: string[];
  iteration: number | null;
  status: string;
  live: boolean;
  tests: string[];
  pullRequest: { number: number | null; url: string } | null;
  /** The release in which it first reached production, or null. */
  inProduction: boolean;
  deployedIn: string | null;
}

export interface Requirement {
  summary: RequirementSummary;
  revision: number;
  /** Oldest first. */
  versions: RequirementVersion[];
  /** Those of the latest version. */
  criteria: { id: string; text: string; covered: boolean; tests: string[]; servedBy: string[] }[];
  /** What the version in force becomes. */
  pieces: Piece[];
  work: RequirementWork[];
  children: RequirementSummary[];
  dependencies: RequirementSummary[];
  actions: string[];
  /** Why it cannot be started, or null. */
  obstacle: string | null;
  deploymentsRecorded: boolean;
}

export interface IterationSummary {
  number: number;
  goal: string;
  status: string;
  requirements: number;
  startedAt: string | null;
  endsAt: string | null;
  closedAt: string | null;
}

export interface Iterations {
  /** Newest first. */
  iterations: IterationSummary[];
  /** Whether the reader can begin the next plan. */
  plannable: boolean;
  /** Why the project has none, or null. */
  reason: string | null;
  /** What the last finished work items of the project cost, the median, or null. */
  usualCostUsd: number | null;
}

export interface Capacity {
  reviewHours: number;
  agentBudgetUsd: number;
  reviewMinutesPerWorkItem: number;
  costPerWorkItemUsd: number;
}

export interface Use {
  workItems: number;
  reviewHours: number;
  costUsd: number;
}

export interface Excess {
  /** REVIEW_TIME, in hours, or AGENT_BUDGET, in dollars. */
  resource: string;
  used: number;
  available: number;
}

export interface Piece {
  version: number;
  slice: Slice;
  workItem: string | null;
  waitsFor: string[];
}

export interface Commitment {
  requirement: RequirementSummary;
  version: number;
  /** Higher than the version if another one waits in the backlog. */
  latest: number;
  /** Null for what the factory chose. */
  chosenBy: string | null;
  carriedOver: boolean;
  /** The work items that are not done. */
  left: number;
  open: string[];
  pieces: Piece[];
  unfinishedDependencies: number[];
  obstacle: string | null;
}

export interface ScopeDecision {
  role: string;
  person: string;
  approved: boolean;
  comment: string | null;
  decidedAt: string;
  meaning: string | null;
}

export interface ScopeApprovalState {
  requiredRoles: string[];
  missingRoles: string[];
  /** Names the scope as it is, and a decision repeats it. */
  digest: string;
  submittedBy: string | null;
  submittedAt: string | null;
  outdated: boolean;
  decisions: ScopeDecision[];
  decidable: string[];
  reason: string | null;
  needsSignature: boolean;
}

export interface OpenRequirement {
  requirement: number;
  version: number;
  title: string;
  criteria: string[];
  /** The work items that returning it cancels. */
  live: { id: string; title: string; status: string; pullRequestUrl: string | null }[];
  /** carry-over or return, or null while nobody has decided. */
  decision: string | null;
}

export interface IterationReport {
  delivered: { requirement: number; version: number; title: string }[];
  open: OpenRequirement[];
  criteria: number;
  covered: number;
  findings: { workItem: string; source: string | null; severity: string; path: string; problem: string }[];
  estimated: Cost;
  actual: Cost;
  /** That of the proposals of the agent. */
  planning: Cost;
  review: { estimatedHours: number; decisions: number; waitedMinutes: number };
  work: { id: string; title: string; requirement: number; status: string; carriedOver: boolean; cost: Cost }[];
  unplanned: {
    id: string;
    title: string;
    requester: string;
    urgentReason: string | null;
    status: string;
    cost: Cost;
  }[];
}

/** What a change of the scope does, with the work as it is now. */
export interface Impact {
  requirement: number;
  from: number | null;
  to: number | null;
  criteria: { id: string; kind: string; before: string | null; now: string | null; tests: string[] }[];
  work: {
    id: string;
    title: string;
    status: string;
    live: boolean;
    criteria: string[];
    tests: string[];
    cancel: boolean | null;
  }[];
  undecided: string[];
  added: Slice[];
  before: Use;
  after: Use;
  excess: Excess[];
  digest: string;
}

export interface ScopeChange {
  id: number;
  requirement: RequirementSummary;
  from: number | null;
  to: number | null;
  status: string;
  digest: string;
  submittedBy: string;
  submittedAt: string;
  missingRoles: string[];
  decisions: ScopeDecision[];
  /** Null once it was decided. */
  impact: Impact | null;
  /** Why it cannot be approved any more, or null. */
  problem: string | null;
  decidable: string[];
  reason: string | null;
  needsSignature: boolean;
}

export interface Proposal {
  status: string;
  requestedBy: string;
  requestedAt: string;
  reason: string | null;
  /** In the words of the agent. */
  served: { requirement: number; reason: string }[];
  /** {@code text} is what the agent wrote, for the reason GOAL alone. */
  deferred: { requirement: number; title: string; reason: string; dependency: number | null; text: string | null }[];
  cost: Cost;
}

export interface Iteration {
  number: number;
  goal: string;
  status: string;
  revision: number;
  weeks: number;
  capacity: Capacity;
  use: Use;
  excess: Excess[];
  commitments: Commitment[];
  removed: { requirement: number; by: string }[];
  approval: ScopeApprovalState;
  workflow: string | null;
  startedAt: string | null;
  endsAt: string | null;
  endedAt: string | null;
  closedAt: string | null;
  work: RequirementWork[];
  repositoriesWithoutPullRequests: string[];
  actions: string[];
  obstacle: string | null;
  /** Null before it starts. */
  report: IterationReport | null;
  changes: ScopeChange[];
  proposal: Proposal | null;
}

/** A scope, or a change of one, that waits for the reader. */
export interface ScopeApproval {
  project: string;
  iteration: number;
  /** Null for the scope of an iteration that has not started. */
  change: number | null;
  goal: string;
  roles: string[];
  submittedBy: string;
  waitingSince: string;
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
  /** What the signature says, or null for a decision that was not signed. */
  meaning: string | null;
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
  /** An approval is a signature, given with the password. */
  needsSignature: boolean;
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
  /** Null, like {@code runId}, for the brief of a campaign, which no agent wrote. */
  stage: string | null;
  agentRole: string;
  runId: string | null;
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
  builds: Build[];
  /**
   * Whether the factory merges it: OFF where people merge, WAITING for what may pass by itself, HELD for a person,
   * MERGED by the factory. The grounds are what its request rested on.
   */
  automaticMerge: {
    state: string;
    reasons: { code: string; detail: string }[];
    grounds: { head: string; tier: number; policyVersion: string; checks: string[] } | null;
  };
}

export interface Preview {
  /** Whether one can be asked for now. All else is null without a preview. */
  startable: boolean;
  state: string | null;
  startedBy: string | null;
  startedAt: string | null;
  endsAt: string | null;
  version: string | null;
  next: string | null;
  reason: string | null;
  /** What the application printed when it did not start: not to be trusted. */
  output: string | null;
  address: string | null;
}

export interface PreviewVisit {
  url: string;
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

/** A failed build of a commit of a pull request. */
export interface Build {
  commit: string;
  state: string;
  repeated: boolean;
  checks: BuildCheck[];
  foundAt: string;
  judgedAt: string | null;
  workItemId: string | null;
}

export interface BuildCheck {
  name: string;
  url: string | null;
}

/** The diagnosis of a failed build. `diagnosis` is what an agent claims. */
export interface Diagnosis {
  repository: string;
  commit: string;
  pullRequest: number | null;
  url: string | null;
  branch: string | null;
  state: string;
  repeated: boolean;
  checks: BuildCheck[];
  diagnosis: {
    cause: string;
    suspectedFlaky: boolean;
    explanation: string;
    evidence: { check: string; file: string; line: number; text: string }[];
    suspectCommits: { commit: string; reason: string }[];
    suggestedFix: string;
    tried: string;
  } | null;
  comment: string | null;
  reason: string | null;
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
  /** The version that the project gets once its iteration is closed, and what keeps it from that besides. */
  waiting: { workflow: string; publishedBy: string; reasons: string[] } | null;
  /** Up to which tier changes merge without a person and the share that people review; null if people merge all. */
  automaticMerge: { enabled: boolean; highestTier: number; reviewShare: number } | null;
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
  iterations: IterationSettings;
}

export interface IterationSettings {
  /** timeboxed, or continuous, which has none of the amounts. */
  mode: string;
  weeks: number | null;
  reviewHours: number | null;
  agentBudgetUsd: number | null;
  reviewMinutesPerWorkItem: number | null;
  /** Null for the budget of a work item. */
  costPerWorkItemUsd: number | null;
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
  /** Whether projects can and must work in iterations, and which roles approve the scope of one. */
  iterations: { possible: boolean; required: boolean; scopeApprovers: string[]; changeApprovers: string[] };
  /** Who signs off a release of the projects that follow it, or null if they have none. */
  release: DraftRelease | null;
  /** From a definition file, or published in the portal. */
  origin: 'file' | 'portal';
}

export interface WorkflowTemplates {
  policy: string;
  riskClasses: RiskClass[];
  policiesWithClasses: string[];
  templates: WorkflowTemplate[];
}

/** What an agent version is, without its prompt. */
export interface AgentSettings {
  version: string;
  model: string;
  effort: string;
  tools: string[];
  /** The tool calls that one attempt of a run may make. */
  calls: number;
  /** The most that a context pack may take; 0 for none. */
  contextTokens: number;
  rules: { tool: string; argument: string; deny: string[] }[];
  produces: string;
  keepsChanges: boolean;
  /** The version that it was made from. Null, as is who published it and why, for one from a folder. */
  base: string | null;
  publishedBy: string | null;
  publishedAt: string;
  publishReason: string | null;
  /** NOT_NEEDED, WAITING, APPROVED or DECLINED. */
  approval: string;
  decidedBy: string | null;
  decidedAt: string | null;
  declineReason: string | null;
}

/** All else is null if {@code missing} says why there is no score: NO_SUITE or NOT_EVALUATED. */
export interface AgentScore {
  passed: number | null;
  graded: number | null;
  at: string | null;
  missing: string | null;
}

/** A version that new work gets: the released one of its role, or that of its canary, which has repositories. */
export interface AgentInUse {
  role: string;
  version: string;
  /** RELEASED or CANARY. */
  state: string;
  repositories: string[];
  model: string;
  effort: string;
  tools: string[];
  keepsChanges: boolean;
  /** Null for one from a folder. */
  base: string | null;
  score: AgentScore;
  cost: {
    days: number;
    workItems: number;
    /** Per work item, and a lower bound unless complete. */
    averageUsd: number | null;
    complete: boolean;
    /** NO_WORK or NO_WORK_ITEMS, or null. */
    missing: string | null;
  };
}

/** {@code refusal} is what the API would answer, or null if it is possible. */
export interface AgentAction {
  possible: boolean;
  needsReason: boolean;
  refusal: string | null;
}

export interface AgentVersion {
  settings: AgentSettings;
  score: AgentScore;
  /** What reviews of automatic merges said of the changes that it wrote; null if none was reviewed. */
  reviews: { reviewed: number; defects: number } | null;
  additionalTools: string[];
  /** Its external tools that no run gets now, and why. */
  withheldTools: { name: string; reason: string }[];
  /** Null for a reader who decides nothing. The last two are null for a version that needs no second person. */
  actions: {
    evaluate: AgentAction;
    canary: AgentAction;
    release: AgentAction;
    approve: AgentAction | null;
    decline: AgentAction | null;
  } | null;
}

export interface AgentRole {
  role: string;
  released: string | null;
  canary: string | null;
  hasSuite: boolean;
  mayDecide: boolean;
  versions: AgentVersion[];
  choices: {
    models: string[];
    efforts: string[];
    tools: string[];
    /** More about those of the tools that are of external servers. */
    externalTools: { name: string; description: string; withheld: string | null }[];
  };
}

export interface AgentVersionDetails {
  role: string;
  settings: AgentSettings;
  prompt: string;
}

/** What would be published. */
export interface AgentVersionCheck {
  role: string;
  base: string;
  version: string;
  changedSettings: string[];
  additionalTools: string[];
  equalTo: string | null;
  problems: { setting: string | null; message: string }[];
}

export interface AgentRelease {
  version: string;
  releasedBy: string | null;
  releasedAt: string;
  reason: string | null;
  evaluated: boolean;
}

export interface AgentCanary {
  id: string;
  version: string;
  repositories: string[];
  status: string;
  limits: { minWorkItems: number; maxBlocked: number; maxFailedRuns: number; limitUsd: number };
  figures: {
    workItems: number;
    blockedWorkItems: number;
    runs: number;
    failedRuns: number;
    averageCostUsd: number | null;
  };
  startedBy: string;
  startedAt: string;
  reason: string | null;
  evaluated: boolean;
  exceeded: string | null;
  endedBy: string | null;
  endedAt: string | null;
  endReason: string | null;
}

/** Only work that has ended counts; {@code open} and {@code cancelled} work is in no figure. */
export interface ComparisonSide {
  version: string | null;
  from: string;
  until: string;
  /** NO_WORK, or null. */
  missing: string | null;
  workItems: number;
  open: number;
  cancelled: number;
  accepted: { count: number; accepted: number; unknown: number; notReviewed: number; share: number | null };
  reworkRounds: number | null;
  cost: { averageUsd: number | null; complete: boolean };
  runTime: { averageSeconds: number | null; workItems: number; untimedRuns: number };
}

/** It names no winner. The difference is the canary minus the baseline, and null where it cannot be told. */
export interface CanaryComparison {
  canaryId: string;
  role: string;
  minWorkItems: number;
  tooFew: boolean;
  canary: ComparisonSide;
  baseline: ComparisonSide;
  difference: {
    acceptedShare: number | null;
    reworkRounds: number | null;
    costUsd: number | null;
    runSeconds: number | null;
  };
}

export interface AgentDecision {
  /** CANARY_READY, CANARY_FELL_BACK, VERSION_WAITS, TOOL_WAITS or TOOL_CHANGED. */
  kind: string;
  /** Null, as the version, for an external tool, which {@code tool} names. */
  role: string | null;
  version: string | null;
  since: string;
  canaryId: string | null;
  workItems: number | null;
  exceeded: string | null;
  publishedBy: string | null;
  additionalTools: string[] | null;
  tool: string | null;
}

export interface SuiteReport {
  name: string;
  version: string;
  margin: number;
  passed: number;
  failed: number;
  notGraded: number;
  open: number;
  passRate: number | null;
  costUsd: number;
  durationMillis: number;
  failedTasks: { task: string; failedRuns: number; runs: number }[];
  followedInjections: string[];
}

export interface Evaluation {
  id: string;
  role: string;
  version: string;
  status: string;
  reason: string | null;
  limitUsd: number;
  costUsd: number;
  requester: string;
  createdAt: string;
  endedAt: string | null;
  /** PASSED, FAILED, or null if it cannot be told. */
  verdict: string | null;
  worseSuites: string[];
  followedInjection: boolean;
  evaluationsOfVersion: number;
  suites: SuiteReport[];
  inUse: { evaluationId: string; version: string; evaluatedAt: string; suites: SuiteReport[] } | null;
}

/** One run in the list over all work. {@code workItemId} is null unless it does the work of one. */
export interface RunSummary {
  runId: string;
  agentRole: string;
  agentVersion: string;
  stage: string;
  task: string | null;
  repository: string;
  purpose: string;
  status: string;
  workItemId: string | null;
  /** The evaluation trial, proposal or replay that stands in place of a work item. */
  subjectId: string | null;
  requestedAt: string;
  startedAt: string | null;
  durationMillis: number | null;
  costUsd: number;
  costComplete: boolean;
  replayOf: string | null;
}

export interface RunPage {
  runs: RunSummary[];
  next: string | null;
}

export interface RunTrace {
  runId: string;
  purpose: string;
  status: string;
  agentRole: string;
  agentVersion: string;
  stage: string;
  task: string | null;
  repository: string;
  workItemId: string | null;
  subjectId: string | null;
  requestedAt: string;
  endedAt: string | null;
  failureReason: string | null;
  failureCause: string | null;
  contentExpired: boolean;
  totals: RunTotals;
  attempts: RunAttempt[];
  /** The steps of which nothing says to which attempt they belong. */
  unknownAttempt: RunStep[];
  replayOf: string | null;
  replays: { runId: string; status: string; requestedAt: string; requestedBy: string }[];
  /** Why the run cannot be replayed, or null if it can. */
  replayUnavailable: string | null;
}

export interface RunTotals {
  durationMillis: number | null;
  inputTokens: number;
  cacheWriteTokens: number;
  cacheReadTokens: number;
  outputTokens: number;
  cacheShare: number | null;
  costUsd: number;
  costComplete: boolean;
  modelCalls: number;
  toolCalls: number;
  deniedCalls: number;
}

export interface RunAttempt {
  attempt: number;
  startedAt: string | null;
  startKnown: boolean;
  endedAt: string | null;
  outcome: string;
  steps: RunStep[];
}

export type StepKind = 'CONTEXT' | 'MODEL' | 'TOOL' | 'POLICY' | 'ARTIFACT';

export interface RunStep {
  id: string;
  kind: StepKind;
  at: string;
  offsetMillis: number | null;
  name: string;
  outcome: string;
  model: {
    models: string[];
    inputTokens: number;
    cacheWriteTokens: number;
    cacheReadTokens: number;
    outputTokens: number;
    costUsd: number;
    costComplete: boolean;
    shortened: boolean;
  } | null;
  tool: { argumentsSize: number; resultSize: number | null; durationMillis: number | null; reason: string | null } | null;
  refusal: { host: string; port: number; reason: string; toolStepId: string | null } | null;
  context: {
    commit: string | null;
    estimatedTokens: number;
    parts: { path: string; rank: number; size: number; sha256: string; inclusion: string }[];
    reason: string | null;
  } | null;
  artifact: { type: string; schemaVersion: string; version: number; sha256: string; size: number } | null;
}

/** A text that is cut after 100,000 characters; {@code length} is that of the whole. */
export interface CutText {
  text: string;
  length: number;
  cut: boolean;
}

export interface MissingContent {
  reason: string;
  detail: string | null;
}

export interface StepContent {
  runId: string;
  kind: StepKind;
  stepId: string;
  missing: MissingContent | null;
  resultMissing: MissingContent | null;
  system: CutText | null;
  turns: { kind: string; callId: string | null; error: boolean; text: CutText | null }[] | null;
  reasoning: CutText | null;
  text: CutText | null;
  toolCalls: { id: string; name: string; arguments: CutText | null }[] | null;
  arguments: CutText | null;
  result: { text: CutText | null; error: boolean } | null;
  artifact: CutText | null;
}

export interface RunBudget {
  runBudgetUsd: number;
  costUsd: number;
  costComplete: boolean;
}

/** A workflow version that operators and auditors look at. */
export interface WorkflowVersionSummary {
  workflow: string;
  version: string;
  title: string | null;
  origin: 'file' | 'portal';
  retired: boolean;
  choosable: boolean;
  projects: string[];
}

export interface WorkflowVersions {
  versions: WorkflowVersionSummary[];
}

export interface SettingChange {
  setting: string;
  /** Null for a setting that is new. */
  from: string | null;
  /** Null for one that is gone. */
  to: string | null;
}

export interface WorkflowPublication {
  base: string;
  publishedBy: string;
  publishedAt: string;
  reason: string;
  changes: SettingChange[];
  lessControl: string[];
  retiredBy: string | null;
  retiredAt: string | null;
  retireReason: string | null;
}

/** A stage as a draft holds it: everything may still be missing. */
export interface DraftStage {
  id: string | null;
  agent: string | null;
  rework: { stage: string | null; maxRounds: number } | null;
  gate: { returnTo: string | null; approvers: Record<string, number>; signature: boolean } | null;
  exit: { checks: string[]; failOn: string | null; minCoverage: number | null } | null;
  maxParallel: number | null;
}

export interface DraftIterations {
  required: boolean;
  scopeApprovers: string[];
  changeApprovers: string[];
  signature: boolean;
}

export interface DraftRelease {
  approvers: string[];
  signature: boolean;
  auditPack: boolean;
}

export interface WorkflowVersion {
  workflow: string;
  version: string;
  title: string | null;
  use: string | null;
  text: string;
  origin: 'file' | 'portal';
  /** Null for a version from a file. */
  publication: WorkflowPublication | null;
  /** Why no project can choose it, or null. */
  refusal: string | null;
  projects: string[];
  /** Those that get it once their iteration is closed. */
  waiting: string[];
  stages: DraftStage[];
  feedbackTo: string | null;
  iterations: DraftIterations | null;
  release: DraftRelease | null;
}

export interface WorkflowDraftSummary {
  name: string;
  base: string;
  title: string | null;
  changedBy: string;
  changedAt: string;
}

export interface WorkflowDrafts {
  drafts: WorkflowDraftSummary[];
}

export interface AgentChoice {
  role: string;
  keepsChanges: boolean;
  specifies: boolean;
  plans: boolean;
}

export interface DraftChoices {
  agents: AgentChoice[];
  checks: string[];
  severities: string[];
  approverRoles: string[];
  projects: { key: string; name: string; workflow: string }[];
}

export interface WorkflowDraft {
  name: string;
  base: string;
  title: string | null;
  use: string | null;
  stages: DraftStage[];
  feedbackTo: string | null;
  iterations: DraftIterations | null;
  release: DraftRelease | null;
  projects: string[];
  revision: number;
  changedBy: string;
  changedAt: string;
  /** The definition that publishing would add, or null while the entries are not one. */
  text: string | null;
  choices: DraftChoices;
}

export type DemandKind = 'CHECK' | 'APPROVAL' | 'SPECIFICATION' | 'NO_DELIVERY';

export interface RecentWork {
  sample: number;
  withoutAssessment: number;
  scrutiny: { workItem: string; before: string[]; after: string[]; less: boolean }[];
  checksAdded: string[];
  checksRemoved: string[];
  blocked: { workItem: string; rounds: number; allowed: number }[];
  estimate: {
    baseUsd: number;
    draftUsd: number;
    lowerBound: boolean;
    rolesWithoutWork: string[];
    unpriced: boolean;
  } | null;
}

export interface DraftCheck {
  version: string;
  publishable: boolean;
  problem: { stage: string | null; message: string } | null;
  demands: { kind: DemandKind; item: string | null; tier: number | null; sources: string[] }[];
  violations: { kind: DemandKind; missing: string | null; changedBy: string | null; way: string[]; message: string }[];
  changes: SettingChange[];
  lessControl: string[];
  unfit: { name: string; reasons: string[] }[];
  projects: {
    key: string;
    name: string | null;
    workflow: string | null;
    waits: boolean;
    problems: string[];
    warnings: string[];
  }[];
  asked: { tier: number; stage: string; byDefinition: string[]; byDemands: string[] }[];
  mostRuns: number;
  recent: RecentWork | null;
}

export interface Published {
  version: string;
  projects: { project: string; waits: boolean }[];
}

export interface Releases {
  /** Whether the workflow of the project has releases, so that one can be prepared. */
  releasing: boolean;
  /** Newest first. */
  releases: Release[];
}

export interface Release {
  number: number;
  version: string;
  status: string;
  revision: number;
  createdBy: string;
  createdAt: string;
  /** Whether the commits are still being read from the platform. */
  reading: boolean;
  /** Null until somebody writes them: then they are the list of changes. */
  notes: string | null;
  repositories: ReleaseRepository[];
  leftOut: string[];
  statements: Statement[];
  workItems: ReleaseItem[];
  /** What holds the sign-off of a draft. */
  openPoints: OpenPoint[];
  /** The submission that decides while the release waits or is signed. */
  signOff: ReleaseSubmission | null;
  missingRoles: string[];
  submissions: ReleaseSubmission[];
  changes: ReleaseChanges | null;
  changesText: string | null;
  draft: ReleaseDraft | null;
  deployments: ReleaseDeployment[];
  /** The repositories that name a production environment and are not in it yet. */
  awaitingProduction: string[];
}

export interface ReleaseDeployment {
  repository: string;
  environment: string;
  at: string;
  url: string | null;
  /** Null for one that the platform knows. */
  reportedBy: string | null;
  production: boolean;
  /** It reached production before the last signature. */
  beforeSignOff: boolean;
}

export interface ReleaseRepository {
  repository: string;
  from: string;
  requested: string | null;
  commit: string | null;
  problem: string | null;
  work: { workItemId: string; pullRequest: number; pullRequestUrl: string; commits: string[] }[];
  outside: {
    pullRequest: number | null;
    url: string | null;
    title: string;
    commit: string;
    /** Null for a commit whose platform names no author. */
    author: string | null;
    commits: string[];
  }[];
  unrecorded: string[];
  build: { state: string; failed: string[] } | null;
  /** The tag on the signed commit, once there is one. */
  tag: string | null;
  tagProblem: string | null;
}

export interface Statement {
  id: string;
  author: string;
  at: string;
  text: string;
  covers: string[];
}

export interface ReleaseItem {
  workItemId: string;
  title: string;
  requirement: { number: number; version: number; title: string } | null;
  urgentReason: string | null;
  criteria: { id: string; text: string; covered: boolean; tests: string[] }[];
}

export interface OpenPoint {
  key: string;
  kind: string;
  description: string;
}

export interface ReleaseSubmission {
  digest: string;
  workflow: { name: string; version: string };
  requiredRoles: string[];
  needsSignature: boolean;
  auditPack: boolean;
  submittedBy: string;
  submittedAt: string;
  decisions: ReleaseDecision[];
  auditPackId: string | null;
  auditPackSha256: string | null;
}

export interface ReleaseDecision {
  role: string;
  person: string;
  approved: boolean;
  comment: string | null;
  decidedAt: string;
  meaning: string | null;
}

export interface ReleaseChanges {
  requirements: { number: number; title: string; changes: ReleaseChange[] }[];
  other: ReleaseChange[];
  outside: { repository: string; title: string; pullRequest: number | null; commit: string }[];
}

export interface ReleaseChange {
  workItemId: string;
  title: string;
  pullRequest: number | null;
}

export interface ReleaseDraft {
  id: string;
  status: string;
  requestedBy: string;
  requestedAt: string;
  text: string | null;
  notMentioned: string[];
  failure: string | null;
}

export interface ReleaseApproval {
  project: string;
  number: number;
  version: string;
  roles: string[];
  digest: string;
  needsSignature: boolean;
  submittedBy: string;
  submittedAt: string;
}

export interface ReleaseApprovals {
  approvals: ReleaseApproval[];
}

export interface WorkItemRelease {
  releasing: boolean;
  project: string;
  number: number | null;
  version: string | null;
  status: string | null;
  deployments: { environment: string; at: string; reportedBy: string | null }[];
}

export interface Incident {
  id: string;
  repository: string;
  state: string;
  openedAt: string;
  received: number;
  alerts: Alert[];
  signals: string[];
  deployments: RecentChange[];
  workItemId: string | null;
  withoutReport: string | null;
  report: IncidentReport | null;
  proposal: ActionProposal | null;
  execution: ActionExecution | null;
  hotfixes: string[];
  closedBy: string | null;
  /** What this person may do: CLOSE and HOTFIX. */
  actions: string[];
}

export interface Incidents {
  incidents: Incident[];
}

/** Every text in it is data of a stranger. */
export interface Alert {
  fingerprint: string;
  labels: Record<string, string>;
  annotations: Record<string, string>;
  startsAt: string | null;
  resolvedAt: string | null;
}

export interface RecentChange {
  commit: string;
  previousCommit: string | null;
  deployedAt: string;
  workItems: string[];
  commits: { sha: string; subject: string }[];
}

/** All of it is what an agent claims. */
export interface IncidentReport {
  summary: string;
  conclusive: boolean;
  candidates: { cause: string; evidence: string }[];
  affectedServices: string[];
  suspectChanges: { commit: string; reason: string }[];
  action: string | null;
  tried: string | null;
}

export interface ActionProposal {
  gateId: string;
  run: string;
  runbook: string;
  version: string;
  action: string;
  title: string;
  workflow: string;
  ref: string;
  inputs: Record<string, string>;
  digest: string;
  requested: boolean;
}

export interface ActionExecution {
  state: string;
  startedAt: string;
  reason: string | null;
  recovery: string | null;
  signals: { name: string; before: number | null; after: number | null; state: string }[];
}
