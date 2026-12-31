/** The lengths of a period that the API knows, and the one of the first visit. */
export const PERIODS = [7, 14, 30, 90];
export const DEFAULT_DAYS = '30';

/** What the figures cover. It is in the address, so that it can be shared. */
export interface Scope {
  days: string;
  projects: string[];
}

export function scopeOf(address: URLSearchParams): Scope {
  return { days: address.get('days') ?? DEFAULT_DAYS, projects: projectsOf(address) };
}

function projectsOf(address: URLSearchParams): string[] {
  return [...new Set(address.getAll('project').filter((key) => key !== ''))];
}

/** Such as {@code ?days=14&project=payments}. */
export function search(parts: [name: string, value: string][], projects: string[] = []): string {
  const all = new URLSearchParams([...parts, ...projects.map((key): [string, string] => ['project', key])]);
  return all.size === 0 ? '' : `?${all.toString()}`;
}

/** What each figure measures, in words. The key is its name in the API. */
export const FIGURES: Record<string, { name: string; measures: string }> = {
  'lead-time': {
    name: 'Lead time',
    measures:
      'The median time from the intent to the merge of its pull request, or to the end of the work in a repository without pull requests. It includes the time that work waited for people.',
  },
  'time-to-production': {
    name: 'Time to production',
    measures:
      'The median time from the intent to the first deployment to production, for the work items that reached production in the period. Lead time ends earlier, with the merge.',
  },
  acceptance: {
    name: 'Accepted without changes',
    measures:
      'The share of the pull requests that people merged or closed that were merged without a request for changes, at an approval or in a review, and without a commit of a person.',
  },
  cost: {
    name: 'Cost per merged pull request',
    measures: 'The average cost of the work items whose pull request was merged, with all their runs.',
  },
};
