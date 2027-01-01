import type { IterationSettings, Project, SetupProblem } from '../api/types';

/** What somebody has entered for a project. The budgets stay text, so that a number is not changed while it is typed. */
export interface Entries {
  name: string;
  riskClass: string;
  workflow: string;
  repositories: string[];
  members: string[];
  approvers: Record<string, string[]>;
  approvals: Record<string, number>;
  workItemBudget: string;
  runBudget: string;
  /** Whether it works in iterations. The amounts are kept when somebody goes back and forth. */
  timeboxed: boolean;
  weeks: string;
  reviewHours: string;
  agentBudget: string;
  reviewMinutes: string;
  costPerWorkItem: string;
  /** Whether the factory merges by itself. The tier and the share are kept when somebody goes back and forth. */
  merges: boolean;
  mergeTier: number;
  reviewShare: string;
}

export const NOTHING: Entries = {
  name: '',
  riskClass: '',
  workflow: '',
  repositories: [],
  members: [],
  approvers: {},
  approvals: {},
  workItemBudget: '',
  runBudget: '',
  timeboxed: false,
  weeks: '2',
  reviewHours: '',
  agentBudget: '',
  reviewMinutes: '',
  costPerWorkItem: '',
  merges: false,
  mergeTier: 0,
  reviewShare: '100',
};

export type Step = 'basics' | 'template' | 'people' | 'iterations';

export function entriesOf(project: Project): Entries {
  return {
    name: project.name,
    riskClass: project.riskClass,
    workflow: project.workflow,
    repositories: project.repositories,
    members: project.members,
    approvers: project.approvers,
    approvals: project.approvals,
    workItemBudget: project.workItemBudgetUsd === null ? '' : String(project.workItemBudgetUsd),
    runBudget: project.runBudgetUsd === null ? '' : String(project.runBudgetUsd),
    timeboxed: project.iterations.mode === 'timeboxed',
    weeks: typed(project.iterations.weeks) || NOTHING.weeks,
    reviewHours: typed(project.iterations.reviewHours),
    agentBudget: typed(project.iterations.agentBudgetUsd),
    reviewMinutes: typed(project.iterations.reviewMinutesPerWorkItem),
    costPerWorkItem: typed(project.iterations.costPerWorkItemUsd),
    merges: project.automaticMerge !== null,
    mergeTier: project.automaticMerge?.highestTier ?? NOTHING.mergeTier,
    reviewShare: typed(project.automaticMerge?.reviewShare ?? null) || NOTHING.reviewShare,
  };
}

function typed(amount: number | null): string {
  return amount === null ? '' : String(amount);
}

/** A draft can come from another release of the portal: what does not have the right form is left out. */
export function entriesOfDraft(content: unknown): Entries {
  const stored = isRecord(content) ? content : {};
  const text = (name: string) => (typeof stored[name] === 'string' ? stored[name] : '');
  return {
    name: text('name'),
    riskClass: text('riskClass'),
    workflow: text('workflow'),
    repositories: names(stored.repositories),
    members: names(stored.members),
    approvers: isRecord(stored.approvers)
      ? Object.fromEntries(Object.entries(stored.approvers).map(([role, people]) => [role, names(people)]))
      : {},
    approvals: isRecord(stored.approvals)
      ? Object.fromEntries(
          Object.entries(stored.approvals).filter((entry): entry is [string, number] => typeof entry[1] === 'number'),
        )
      : {},
    workItemBudget: text('workItemBudget'),
    runBudget: text('runBudget'),
    // One from before iterations says nothing about them, which is continuous flow.
    timeboxed: stored.timeboxed === true,
    weeks: text('weeks') || NOTHING.weeks,
    reviewHours: text('reviewHours'),
    agentBudget: text('agentBudget'),
    reviewMinutes: text('reviewMinutes'),
    costPerWorkItem: text('costPerWorkItem'),
    merges: stored.merges === true,
    mergeTier: stored.mergeTier === 1 ? 1 : 0,
    reviewShare: text('reviewShare') || NOTHING.reviewShare,
  };
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}

function names(value: unknown): string[] {
  return Array.isArray(value) ? value.filter((name) => typeof name === 'string') : [];
}

/** Null for a budget that is left out, and undefined for one that is no amount. */
export function amountOf(text: string): number | null | undefined {
  const typed = text.trim();
  if (typed === '') {
    return null;
  }
  return /^\d+([.]\d+)?$/.test(typed) ? Number(typed) : undefined;
}

/** What only the form can know: a text that is no number never reaches the API. */
export function unreadable(entries: Entries): SetupProblem[] {
  const budget = [entries.workItemBudget, entries.runBudget].some((text) => amountOf(text) === undefined);
  const amounts = [entries.weeks, entries.reviewHours, entries.agentBudget, entries.reviewMinutes, entries.costPerWorkItem];
  return [
    ...(entries.merges && !/^\d+$/.test(entries.reviewShare.trim())
      ? [{ step: 'people', message: 'The share of merges that people review is a whole number of per cent.' }]
      : []),
    ...(budget ? [{ step: 'basics', message: 'A budget must be an amount in US dollars, such as 12.50.' }] : []),
    ...(entries.timeboxed && amounts.some((text) => amountOf(text) === undefined)
      ? [{ step: 'iterations', message: 'Enter only numbers for the iterations, such as 60 or 12.50.' }]
      : []),
    ...(entries.timeboxed && [entries.weeks, entries.reviewMinutes].some((text) => text.includes('.'))
      ? [{ step: 'iterations', message: 'Weeks and minutes are whole numbers.' }]
      : []),
  ];
}

/** How the project iterates, as the API takes and shows it. */
export function iterationsOf(entries: Entries): IterationSettings {
  const amount = (text: string) => (entries.timeboxed ? (amountOf(text) ?? null) : null);
  return {
    mode: entries.timeboxed ? 'timeboxed' : 'continuous',
    weeks: whole(amount(entries.weeks)),
    reviewHours: amount(entries.reviewHours),
    agentBudgetUsd: amount(entries.agentBudget),
    reviewMinutesPerWorkItem: whole(amount(entries.reviewMinutes)),
    costPerWorkItemUsd: amount(entries.costPerWorkItem),
  };
}

/** What is not whole is refused before it is sent. */
function whole(amount: number | null): number | null {
  return amount === null || Number.isInteger(amount) ? amount : null;
}

/** What the project does about automatic merging, as the API shows it; null where people merge everything. */
export function automaticMergeOf(entries: Entries) {
  return entries.merges
    ? { enabled: true, highestTier: entries.mergeTier, reviewShare: Number(entries.reviewShare.trim()) }
    : null;
}

/** As the API takes them, for a new project or, with a revision, for one that exists. */
export function settingsOf(key: string, entries: Entries, revision?: number, merged = false) {
  const merging = automaticMergeOf(entries);
  return {
    key,
    ...(revision === undefined ? {} : { revision }),
    name: entries.name,
    riskClass: entries.riskClass === '' ? null : entries.riskClass,
    workflow: entries.workflow === '' ? null : entries.workflow,
    repositories: entries.repositories,
    members: entries.members,
    approvers: Object.fromEntries(Object.entries(entries.approvers).filter(([, people]) => people.length > 0)),
    approvals: entries.approvals,
    workItemBudgetUsd: amountOf(entries.workItemBudget) ?? null,
    runBudgetUsd: amountOf(entries.runBudget) ?? null,
    iterations: iterationsOf(entries),
    // Left out it keeps what the project has, so only a project that had it says that it is turned off.
    ...(merging !== null ? { automaticMerge: merging } : merged ? { automaticMerge: { enabled: false } } : {}),
  };
}

/** The same settings in the form in which a project shows them. */
export function shown(entries: Entries) {
  return {
    ...entries,
    workItemBudgetUsd: amountOf(entries.workItemBudget) ?? null,
    runBudgetUsd: amountOf(entries.runBudget) ?? null,
    iterations: iterationsOf(entries),
    automaticMerge: automaticMergeOf(entries),
  };
}
