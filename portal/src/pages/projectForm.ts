import type { Project, SetupProblem } from '../api/types';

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
};

export type Step = 'basics' | 'template' | 'people';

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
  };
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
  return [entries.workItemBudget, entries.runBudget].some((budget) => amountOf(budget) === undefined)
    ? [{ step: 'basics', message: 'A budget must be an amount in US dollars, such as 12.50.' }]
    : [];
}

/** As the API takes them, for a new project or, with a revision, for one that exists. */
export function settingsOf(key: string, entries: Entries, revision?: number) {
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
  };
}

/** The same settings in the form in which a project shows them. */
export function shown(entries: Entries) {
  return {
    ...entries,
    workItemBudgetUsd: amountOf(entries.workItemBudget) ?? null,
    runBudgetUsd: amountOf(entries.runBudget) ?? null,
  };
}
