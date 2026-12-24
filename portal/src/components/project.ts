/** The project of everything that has no other one. */
export const DEFAULT_PROJECT = 'default';

export function projectName(key: string): string {
  return key === DEFAULT_PROJECT ? 'Default project' : `Project ${key}`;
}

/** Such as "code-owner from tier 1, security from tier 2". */
export function rolesFromTiers(roles: Record<string, number>): string {
  return Object.entries(roles)
    .map(([role, tier]) => `${role} from tier ${String(tier)}`)
    .join(', ');
}
