import { useQuery, type UseQueryResult } from '@tanstack/react-query';
import { Link } from 'react-router';
import { queries } from '../api/queries';
import type { AgentDecision, BlockedWork, CampaignSummary, OpenGate, Overview, ReleaseApproval, ScopeApproval } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { projectName } from '../components/project';
import { firstLine } from '../components/text';
import { describe } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Elapsed } from '../components/values';
import { decidesAgents, useSession } from '../shell/session';
import styles from './Dashboard.module.css';

interface Todo {
  key: string;
  to: string;
  /** What the reader is to do. */
  doing: string;
  about: string;
  where: string;
  reason: string | null;
  since: string;
  exact: boolean;
}

/**
 * What the reader can act on, the longest waiting first, in all their projects: a choice of projects hides none of it.
 * What is about agents is asked for only where the role decides about it. The first three answers are those behind the number in the navigation, so that the two cannot differ.
 */
export function NeedsYou({ overview }: { overview: UseQueryResult<Overview> }) {
  const gates = useQuery(queries.openGates);
  const scopes = useQuery(queries.scopeApprovals);
  const releases = useQuery(queries.releaseApprovals);
  const operator = decidesAgents(useSession());
  const agents = useQuery({ ...queries.agentDecisions, enabled: operator });
  const sources = [gates, scopes, releases, overview, ...(operator ? [agents] : [])];
  const blocked = overview.data?.blocked;
  const todos = [
    ...(gates.data ?? []).map(ofGate),
    ...(scopes.data ?? []).map(ofScope),
    ...(releases.data?.approvals ?? []).map(ofRelease),
    ...(blocked?.items ?? []).map(ofBlocked),
    ...(overview.data?.reviews ?? []).map(ofReview),
    // Only an operator can resume a campaign.
    ...(operator ? (overview.data?.campaigns ?? []).filter(({ status }) => status === 'STOPPED').map(ofCampaign) : []),
    ...(operator ? (agents.data ?? []).map(ofAgent) : []),
  ].sort((one, other) => Date.parse(one.since) - Date.parse(other.since));
  const loading = sources.some((source) => source.data === undefined && source.error === null);
  const failed = sources.filter((source) => source.data === undefined && source.error !== null);
  return (
    <Card title="Needs you" waiting={todos.length > 0}>
      {failed.map((source, index) => (
        <Problem key={index} error={source.error} doing="This list is not complete." />
      ))}
      {loading && <p role="status">Loading…</p>}
      {todos.length === 0 && !loading && failed.length === 0 && <p>Nothing needs you now.</p>}
      {todos.length > 0 && (
        <ul className={ui.list}>
          {todos.map((todo) => (
            <li key={todo.key} className={styles.todo}>
              <Link to={todo.to}>
                <strong>
                  {todo.doing}: <Untrusted text={todo.about} />
                </strong>
              </Link>
              {todo.reason !== null && (
                <p className={styles.reason}>
                  <Untrusted text={todo.reason} />
                </p>
              )}
              <div className={ui.muted}>
                {todo.where} · waiting for {!todo.exact && 'at most '}
                <Elapsed since={todo.since} />
              </div>
            </li>
          ))}
        </ul>
      )}
      {blocked !== undefined && blocked.count > blocked.items.length && (
        <p>
          <Link to="/work-items?status=BLOCKED">All {blocked.count} blocked work items</Link>
        </p>
      )}
    </Card>
  );
}

function ofGate(gate: OpenGate): Todo {
  return {
    key: gate.id,
    to: `/approvals/${gate.id}`,
    doing: gate.subject === 'SPECIFICATION'
        ? 'Decide about the specification'
        : gate.subject === 'ACTION'
          ? 'Decide about an action on production'
          : 'Decide about the change',
    about: firstLine(gate.description),
    where: `${gate.repository} · ${projectName(gate.project)}`,
    reason: null,
    since: gate.waitingSince,
    exact: true,
  };
}

function ofScope(scope: ScopeApproval): Todo {
  const iteration = `iteration ${String(scope.iteration)}`;
  return {
    key: `${scope.project}/${String(scope.iteration)}/${String(scope.change)}`,
    to: `/projects/${scope.project}/iterations/${String(scope.iteration)}`,
    doing:
      scope.change === null
        ? `Decide about the scope of ${iteration}`
        : `Decide about change ${String(scope.change)} of ${iteration}`,
    about: scope.goal === '' ? 'no goal' : firstLine(scope.goal),
    where: projectName(scope.project),
    reason: null,
    since: scope.waitingSince,
    exact: true,
  };
}

function ofRelease(release: ReleaseApproval): Todo {
  return {
    key: `release ${release.project}/${String(release.number)}`,
    to: `/projects/${release.project}/releases/${String(release.number)}`,
    doing: 'Sign off a release',
    about: release.version,
    where: projectName(release.project),
    reason: null,
    since: release.submittedAt,
    exact: true,
  };
}

function ofReview(review: Overview['reviews'][number]): Todo {
  return {
    key: `review of ${review.id}`,
    to: `/work-items/${review.id}/merge-sample`,
    doing: 'Review a merged change',
    about: review.title,
    where: `${review.repository} · ${projectName(review.project)}`,
    reason: null,
    since: review.since,
    exact: true,
  };
}

function ofCampaign(campaign: CampaignSummary): Todo {
  return {
    key: `campaign ${campaign.id}`,
    to: `/campaigns/${campaign.id}`,
    doing: 'Look at a stopped campaign',
    about: campaign.title,
    where: campaign.stopCause === null ? 'stopped' : describe('stopCause', campaign.stopCause).words,
    reason: null,
    since: campaign.createdAt,
    exact: false,
  };
}

function ofBlocked(work: BlockedWork): Todo {
  return {
    key: work.id,
    to: `/work-items/${work.id}`,
    doing: work.actions.includes('ANSWER') ? 'Answer or retry' : 'Retry',
    about: work.title,
    where: `${work.repository} · ${projectName(work.project)}`,
    reason: work.reason,
    since: work.since,
    exact: work.exact,
  };
}

function ofAgent(decision: AgentDecision): Todo {
  const { kind, role, version, exceeded, additionalTools, publishedBy, workItems, tool } = decision;
  const known: Record<string, [doing: string, where: string]> = {
    CANARY_READY: ['Release or withdraw a canary', `${String(workItems)} work items count`],
    CANARY_FELL_BACK: [
      'Look at a canary that fell back',
      exceeded === null ? 'it ended by itself' : describe('exceeded', exceeded).words,
    ],
    VERSION_WAITS: [
      'Approve or decline an agent version',
      `published by ${publishedBy ?? 'somebody'}, with ${(additionalTools ?? []).join(', ') || 'other tools'}`,
    ],
    TOOL_WAITS: ['Ask a security approver to read an external tool', 'no run gets it until then'],
    TOOL_CHANGED: ['Ask a security approver to read a changed tool', 'it is withheld until then'],
  };
  const [doing, where] = known[kind] ?? ['Decide about an agent version', kind];
  return {
    key: `${kind} ${tool ?? `${String(role)} ${String(version)}`}`,
    // Tools are approved over the API: there is no screen of their own.
    to: tool === null ? `/agents/${String(role)}` : '/agents',
    doing,
    about: tool ?? `${String(role)} ${String(version)}`,
    where,
    reason: null,
    since: decision.since,
    exact: true,
  };
}
