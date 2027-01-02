import styles from './Status.module.css';

/** Amber means only that a person must act. */
export type Tone = 'neutral' | 'blue' | 'green' | 'red' | 'amber' | 'purple';

type Words = Record<string, readonly [words: string, tone: Tone]>;

/** Every status of the API in words. The word says it all; the colour only repeats it. */
const STATUSES = {
  workItem: {
    RECEIVED: ['Received', 'neutral'],
    IN_PROGRESS: ['In progress', 'blue'],
    BLOCKED: ['Blocked', 'amber'],
    PAUSED: ['Paused', 'neutral'],
    AWAITING_APPROVAL: ['Waiting for approval', 'amber'],
    DELIVERING: ['Opening the pull request', 'blue'],
    IN_REVIEW: ['Pull request in review', 'amber'],
    DONE: ['Done', 'green'],
    CANCELLED: ['Cancelled', 'neutral'],
  },
  requirement: {
    OPEN: ['Open', 'neutral'],
    PLANNED: ['Planned', 'purple'],
    IN_PROGRESS: ['In progress', 'blue'],
    PARTIALLY_DELIVERED: ['Partially delivered', 'purple'],
    DELIVERED: ['Delivered', 'green'],
    DEPLOYED: ['In production', 'green'],
  },
  iteration: {
    PLANNED: ['Being planned', 'purple'],
    SUBMITTED: ['Scope submitted', 'blue'],
    ACTIVE: ['Active', 'blue'],
    IN_REVIEW: ['In review', 'amber'],
    CLOSED: ['Closed', 'neutral'],
  },
  proposal: {
    RUNNING: ['An agent plans', 'blue'],
    APPLIED: ['Applied', 'green'],
    FAILED: ['Failed', 'red'],
    DISCARDED: ['Not used', 'neutral'],
  },
  scopeChange: {
    SUBMITTED: ['Waiting for approval', 'amber'],
    APPLIED: ['Applied', 'green'],
    REFUSED: ['Refused', 'red'],
    REPLACED: ['Replaced by another one', 'neutral'],
  },
  criterionChange: {
    NEW: ['New', 'purple'],
    CHANGED: ['Changed', 'purple'],
    REMOVED: ['Gone', 'red'],
    UNCHANGED: ['The same', 'neutral'],
  },
  level: {
    epic: ['Epic', 'neutral'],
    feature: ['Feature', 'neutral'],
    story: ['Story', 'neutral'],
  },
  release: {
    DRAFT: ['Draft', 'purple'],
    IN_SIGN_OFF: ['Waiting for sign-off', 'amber'],
    SIGNED: ['Signed', 'blue'],
    RELEASED: ['Released', 'green'],
    CANCELLED: ['Cancelled', 'neutral'],
  },
  releaseBuild: {
    PASSED: ['Build passed', 'green'],
    NONE: ['No checks ran', 'neutral'],
    RUNNING: ['Build running', 'blue'],
    BROKEN: ['Build broken', 'red'],
  },
  releaseDraft: {
    RUNNING: ['An agent writes', 'blue'],
    READY: ['Written by an agent', 'purple'],
    FAILED: ['Failed', 'red'],
  },
  kind: {
    CHANGE: ['Change', 'neutral'],
    REVIEW: ['Review of a pull request', 'neutral'],
    DIAGNOSIS: ['Diagnosis of a failed build', 'neutral'],
    INCIDENT: ['Analysis of an incident', 'neutral'],
    TESTS: ['Tests only', 'neutral'],
  },
  run: {
    QUEUED: ['Waiting for a worker', 'neutral'],
    RUNNING: ['Running', 'blue'],
    SUCCEEDED: ['Succeeded', 'green'],
    DEFECTS_FOUND: ['Found defects', 'red'],
    FAILED: ['Failed', 'red'],
    CANCELLED: ['Cancelled', 'neutral'],
  },
  purpose: {
    WORK: ['Work', 'neutral'],
    TRIAL: ['Evaluation', 'purple'],
    PROPOSAL: ['Proposal of a scope', 'purple'],
    REPLAY: ['Replay', 'purple'],
  },
  attempt: {
    QUEUED: ['Waiting for a worker', 'neutral'],
    RUNNING: ['Running', 'blue'],
    SUCCEEDED: ['Succeeded', 'green'],
    DEFECTS_FOUND: ['Found defects', 'red'],
    FAILED: ['Failed', 'red'],
    CANCELLED: ['Cancelled', 'neutral'],
    LEASE_LOST: ['Its worker was lost', 'red'],
  },
  step: {
    ANSWERED: ['Answered', 'neutral'],
    SHORTENED: ['Shortened the conversation', 'purple'],
    OK: ['Done', 'neutral'],
    ERROR: ['Returned an error', 'red'],
    BROKE: ['Broke', 'red'],
    UNKNOWN: ['Outcome unknown', 'neutral'],
    RUNNING: ['Running', 'blue'],
    DENIED: ['Denied', 'red'],
    REFUSED: ['Refused', 'red'],
    GIVEN: ['Given', 'neutral'],
    NONE: ['Nothing given', 'neutral'],
    STORED: ['Stored', 'neutral'],
  },
  task: {
    WAITING: ['Waiting', 'neutral'],
    RUNNING: ['Running', 'blue'],
    MERGING: ['Being merged', 'blue'],
    BLOCKED: ['Blocked', 'red'],
    DONE: ['Done', 'green'],
  },
  verification: {
    PENDING: ['Waiting to be checked', 'neutral'],
    RUNNING: ['Being checked', 'blue'],
    PASSED: ['Passed', 'green'],
    FAILED: ['Not passed', 'red'],
    BROKEN: ['Could not be checked', 'red'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
  },
  gate: {
    OPEN: ['Waiting for approval', 'amber'],
    APPROVED: ['Approved', 'green'],
    CHANGES_REQUESTED: ['Changes requested', 'red'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
  },
  evidence: {
    PASSED: ['Passed', 'green'],
    ATTENTION: ['Look at this', 'red'],
  },
  coverage: {
    COVERED: ['Covered by a test', 'green'],
    NOT_COVERED: ['No test covers it', 'red'],
    NOT_REPORTED: ['Not reported', 'neutral'],
  },
  pullRequest: {
    REQUESTED: ['Being opened', 'blue'],
    OPEN: ['Open', 'amber'],
    REVISING: ['Being revised', 'blue'],
    FAILED: ['Could not be opened', 'red'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
    EMPTY: ['Not opened: nothing changed', 'neutral'],
    MERGED: ['Merged', 'green'],
    CLOSED: ['Closed without a merge', 'neutral'],
  },
  review: {
    REQUESTED: ['Reading the pull request', 'blue'],
    IMPORTED: ['Being reviewed', 'blue'],
    POSTED: ['Posted', 'green'],
    FAILED: ['Could not be posted', 'red'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
  },
  diagnosis: {
    REQUESTED: ['Reading the build', 'blue'],
    REPEATING: ['Running the failed jobs again', 'blue'],
    PREPARED: ['Being diagnosed', 'blue'],
    POSTED: ['Posted', 'green'],
    FAILED: ['Could not be posted', 'red'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
  },
  campaign: {
    PREPARING: ['Being prepared', 'purple'],
    RUNNING: ['Running', 'blue'],
    STOPPED: ['Stopped', 'amber'],
    DONE: ['Done', 'green'],
    ENDED: ['Ended', 'neutral'],
  },
  stopCause: {
    FAILURES: ['Too many repositories failed', 'amber'],
    BUDGET: ['The budget is used up', 'amber'],
    PERSON: ['Stopped by a person', 'neutral'],
  },
  target: {
    WAITING: ['Waiting', 'neutral'],
    IN_PROGRESS: ['In progress', 'blue'],
    IN_REVIEW: ['Pull request in review', 'amber'],
    MERGED: ['Merged', 'green'],
    NO_CHANGE: ['No change needed', 'green'],
    BLOCKED: ['Blocked', 'amber'],
    CANCELLED: ['Cancelled', 'neutral'],
    LEFT_OUT: ['Left out', 'neutral'],
  },
  search: {
    WAITING: ['Searching', 'blue'],
    FOUND: ['Affected', 'purple'],
    NOT_FOUND: ['Not affected', 'neutral'],
    UNKNOWN: ['Not known', 'red'],
  },
  place: {
    NOT_STARTED: ['Not started', 'neutral'],
    DELIVERY: ['Opening the pull request', 'neutral'],
    REVIEW: ['Pull request in review', 'neutral'],
  },
  verdict: {
    BETTER: ['Better', 'green'],
    WORSE: ['Worse', 'red'],
    EQUAL: ['The same', 'neutral'],
  },
  notAccepted: {
    CLOSED: ['Closed without a merge', 'neutral'],
    GATE: ['Changes were requested at an approval', 'neutral'],
    REVIEW: ['A review requested changes', 'neutral'],
    COMMITS: ['People committed to the branch', 'neutral'],
    SAMPLE_DEFECT: ['A review of the merged change found a defect', 'neutral'],
  },
  agentState: {
    RELEASED: ['Released', 'green'],
    CANARY: ['In canary', 'blue'],
  },
  approval: {
    WAITING: ['Waits for a second person', 'amber'],
    APPROVED: ['Approved by a second person', 'green'],
    DECLINED: ['Declined', 'red'],
  },
  canary: {
    RUNNING: ['Running', 'blue'],
    RELEASED: ['Released', 'green'],
    WITHDRAWN: ['Withdrawn', 'neutral'],
    FELL_BACK: ['Fell back', 'red'],
  },
  exceeded: {
    BLOCKED_WORK_ITEMS: ['too much of its work was blocked', 'red'],
    FAILED_RUNS: ['too many of its runs failed', 'red'],
    AVERAGE_COST: ['its work cost too much', 'red'],
  },
  evaluation: {
    RUNNING: ['Running', 'blue'],
    COMPLETE: ['Complete', 'neutral'],
    INCOMPLETE: ['Incomplete', 'neutral'],
  },
  evaluationVerdict: {
    PASSED: ['Passed', 'green'],
    FAILED: ['Failed', 'red'],
  },
  incident: {
    OPEN: ['Open', 'amber'],
    ANALYSING: ['Being analysed', 'blue'],
    REPORTED: ['Reported', 'amber'],
    ACTING: ['Action agreed', 'blue'],
    CLOSED: ['Closed', 'neutral'],
  },
  execution: {
    STARTING: ['Being started', 'blue'],
    STARTED: ['Started', 'blue'],
    FAILED: ['Could not be started', 'red'],
    UNKNOWN: ['Not known whether it started', 'amber'],
  },
  recovery: {
    RECOVERED: ['Recovered', 'green'],
    NOT_RECOVERED: ['Did not recover', 'red'],
    UNKNOWN: ['Recovery not known', 'amber'],
  },
  signal: {
    PASSED: ['As before', 'green'],
    REGRESSED: ['Worse', 'red'],
    UNKNOWN: ['Not known', 'amber'],
  },
  severity: {
    high: ['High', 'red'],
    medium: ['Medium', 'purple'],
    low: ['Low', 'neutral'],
  },
  finding: {
    NEW: ['New', 'red'],
    OPEN: ['Still open', 'red'],
    FIXED: ['Fixed', 'green'],
  },
} as const satisfies Record<string, Words>;

export type StatusKind = keyof typeof STATUSES;

export const WORK_ITEM_STATUSES = Object.keys(STATUSES.workItem);

export const OPEN_STATUSES = WORK_ITEM_STATUSES.filter((status) => status !== 'DONE' && status !== 'CANCELLED');

/** A status that only a newer server has is shown by its name, in grey. */
export function describe(kind: StatusKind, value: string): { words: string; tone: Tone } {
  const known: Words = STATUSES[kind];
  const found = Object.hasOwn(known, value) ? known[value] : undefined;
  return found === undefined ? { words: value, tone: 'neutral' } : { words: found[0], tone: found[1] };
}

export function Status({ kind, value }: { kind: StatusKind; value: string }) {
  const { words, tone } = describe(kind, value);
  return <Chip tone={tone}>{words}</Chip>;
}

export function Chip({ tone = 'neutral', children }: { tone?: Tone; children: React.ReactNode }) {
  return (
    <span className={`${styles.chip ?? ''} ${styles[tone] ?? ''}`} data-tone={tone}>
      {children}
    </span>
  );
}

export function Tier({ tier }: { tier: number | null | undefined }) {
  return tier === null || tier === undefined ? (
    <Missing why="Tier not assessed" />
  ) : (
    <Chip tone={tier >= 3 ? 'red' : 'neutral'}>Tier {tier}</Chip>
  );
}

/** What has no value says why, so that nobody reads it as zero or as passed. */
export function Missing({ why }: { why: string }) {
  return <span className={styles.missing}>{why}</span>;
}
