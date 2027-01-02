import {
  type Query,
  QueryClient,
  queryOptions,
  skipToken,
  useMutation,
  useQueryClient,
} from '@tanstack/react-query';
import { useRef } from 'react';
import { ApiProblem, get, getChange, getIfAny, post, sendAndRead } from './client';
import type {
  AgentCanary,
  AgentDecision,
  AgentInUse,
  AgentRelease,
  AgentRole,
  AutomaticMerging,
  MergeSample,
  AgentVersionDetails,
  Backlog,
  Budget,
  Campaign,
  CampaignSummary,
  Diagnosis,
  CanaryComparison,
  DeliveryFigures,
  Evaluation,
  FigureWork,
  Gate,
  Impact,
  Incident,
  Incidents,
  Iteration,
  Iterations,
  OpenGate,
  Overview,
  Person,
  Project,
  ProjectChecks,
  ProjectDraft,
  Projects,
  Release,
  ReleaseApprovals,
  Releases,
  WorkItemRelease,
  Preview,
  PullRequest,
  Report,
  Requirement,
  Review,
  Risk,
  RunBudget,
  RunPage,
  RunTrace,
  ScopeApproval,
  Session,
  Specification,
  StepContent,
  Task,
  Usage,
  Verification,
  WorkItem,
  WorkItemPage,
  WorkflowTemplates,
  WorkflowDraft,
  WorkflowDrafts,
  WorkflowVersion,
  WorkflowVersions,
  DraftCheck,
} from './types';

/** How often an open page asks again. Nothing else sets a pace. */
export const POLL_MILLIS = 5_000;
export const MAX_POLL_MILLIS = 60_000;
/** How long after its end the trace of a run is still asked for. */
export const SETTLED_MILLIS = 60_000;

/**
 * While the factory does not answer, the wait grows with the time since its last answer, up to a minute. A refusal
 * that asking again does not change is not repeated.
 */
export function pollInterval(query: Pick<Query, 'state'>, now = Date.now()): number | false {
  const { error, dataUpdatedAt } = query.state;
  if (error instanceof ApiProblem && [401, 403, 404].includes(error.status)) {
    return false;
  }
  if (error === null) {
    return POLL_MILLIS;
  }
  const since = dataUpdatedAt === 0 ? 0 : now - dataUpdatedAt;
  return Math.min(MAX_POLL_MILLIS, Math.max(POLL_MILLIS, since));
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: {
        // The next poll is the next try. A browser that thinks it is offline still reaches a factory on this machine.
        retry: false,
        networkMode: 'always',
        refetchInterval: (query) => pollInterval(query),
        refetchIntervalInBackground: false,
        refetchOnWindowFocus: 'always',
        staleTime: 0,
      },
      mutations: { retry: false, networkMode: 'always' },
    },
  });
}

const id = encodeURIComponent;

export const queries = {
  session: queryOptions({
    queryKey: ['session'],
    queryFn: () => get<Session>('/session'),
    refetchInterval: false,
    staleTime: Infinity,
  }),
  campaigns: queryOptions({
    queryKey: ['campaigns'],
    queryFn: () => get<CampaignSummary[]>('/campaigns'),
  }),
  campaign: (campaignId: string) =>
    queryOptions({
      queryKey: ['campaign', campaignId],
      queryFn: () => get<Campaign>(`/campaigns/${id(campaignId)}`),
    }),
  incidents: queryOptions({
    queryKey: ['incidents'],
    queryFn: () => get<Incidents>('/incidents'),
  }),
  incident: (incidentId: string) =>
    queryOptions({
      queryKey: ['incident', incidentId],
      queryFn: () => get<Incident>(`/incidents/${id(incidentId)}`),
    }),
  automaticMerging: queryOptions({
    queryKey: ['automatic-merging'],
    queryFn: () => get<AutomaticMerging>('/automatic-merging'),
  }),
  mergeSample: (workItem: string) => optionalPart<MergeSample>(workItem, 'merge-sample'),
  repositories: queryOptions({
    queryKey: ['repositories'],
    queryFn: () => get<string[]>('/repositories'),
    refetchInterval: false,
    staleTime: 60_000,
  }),
  workItems: (search: string) =>
    queryOptions({
      queryKey: ['work-items', search],
      queryFn: () => get<WorkItemPage>(`/work-items${search}`),
    }),
  overview: (search: string) =>
    queryOptions({
      queryKey: ['overview', search],
      queryFn: () => get<Overview>(`/overview${search}`),
    }),
  /** Not polled: it rests on much work and hardly changes in seconds. The page has a button to ask again. */
  deliveryFigures: (search: string) =>
    queryOptions({
      queryKey: ['delivery-figures', search],
      queryFn: () => get<DeliveryFigures>(`/delivery-figures${search}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
    }),
  /** Not polled: its period has ended. */
  figureWork: (search: string) =>
    queryOptions({
      queryKey: ['delivery-figures', 'work-items', search],
      queryFn: () => get<FigureWork>(`/delivery-figures/work-items${search}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
    }),
  workItem: (workItem: string) =>
    queryOptions({
      queryKey: ['work-item', workItem],
      queryFn: () => get<WorkItem>(`/work-items/${id(workItem)}`),
    }),
  usage: (workItem: string) => part<Usage>(workItem, 'usage'),
  preview: (workItem: string) => part<Preview>(workItem, 'preview'),
  tasks: (workItem: string) => part<Task[]>(workItem, 'tasks'),
  budget: (workItem: string) => part<Budget>(workItem, 'budget'),
  reports: (workItem: string) => part<Report[]>(workItem, 'reports'),
  verifications: (workItem: string) => part<Verification[]>(workItem, 'verifications'),
  gates: (workItem: string) => part<Gate[]>(workItem, 'gates'),
  specifications: (workItem: string) => part<Specification[]>(workItem, 'specifications'),
  workItemRelease: (workItem: string) => part<WorkItemRelease>(workItem, 'release'),
  risk: (workItem: string) => optionalPart<Risk>(workItem, 'risk'),
  pullRequest: (workItem: string) => optionalPart<PullRequest>(workItem, 'pull-request'),
  review: (workItem: string) => optionalPart<Review>(workItem, 'review'),
  diagnosis: (workItem: string) => optionalPart<Diagnosis>(workItem, 'diagnosis'),
  agentVersions: queryOptions({
    queryKey: ['agent-versions'],
    queryFn: () => get<AgentInUse[]>('/agent-versions'),
  }),
  agentDecisions: queryOptions({
    queryKey: ['agent-decisions'],
    queryFn: () => get<AgentDecision[]>('/agent-decisions'),
  }),
  agentRole: (role: string) =>
    queryOptions({
      queryKey: ['agent', role],
      queryFn: () => get<AgentRole>(agentOf(role)),
    }),
  /** Not polled: a published version never changes, and who decided about it is shown from the role. */
  agentVersion: (role: string, version: string) =>
    queryOptions({
      queryKey: ['agent', role, 'versions', version],
      queryFn: () => get<AgentVersionDetails>(`${agentOf(role)}/versions/${id(version)}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
      staleTime: Infinity,
    }),
  agentReleases: (role: string) =>
    queryOptions({
      queryKey: ['agent', role, 'releases'],
      queryFn: () => get<AgentRelease[]>(`${agentOf(role)}/releases`),
    }),
  agentCanaries: (role: string) =>
    queryOptions({
      queryKey: ['agent', role, 'canaries'],
      queryFn: () => get<AgentCanary[]>(`${agentOf(role)}/canaries`),
    }),
  /** Not polled, as the figures of delivery: it rests on much work and hardly changes in seconds. */
  canaryComparison: (role: string, canary: string) =>
    queryOptions({
      queryKey: ['agent', role, 'canaries', canary, 'comparison'],
      queryFn: () => get<CanaryComparison>(`${agentOf(role)}/canaries/${id(canary)}/comparison`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
    }),
  evaluations: (role: string) =>
    queryOptions({
      queryKey: ['agent', role, 'evaluations'],
      queryFn: () => get<Evaluation[]>(`/evaluations?role=${id(role)}`),
    }),
  openGates: queryOptions({
    queryKey: ['gates'],
    queryFn: () => get<OpenGate[]>('/gates'),
  }),
  gate: (gate: string) =>
    queryOptions({
      queryKey: ['gate', gate],
      queryFn: () => get<Gate>(`/gates/${id(gate)}`),
    }),
  projects: queryOptions({
    queryKey: ['projects'],
    queryFn: () => get<Projects>('/projects'),
  }),
  project: (key: string) =>
    queryOptions({
      queryKey: ['project', key],
      queryFn: () => get<Project>(`/projects/${id(key)}`),
    }),
  requirements: (key: string) =>
    queryOptions({
      queryKey: ['project', key, 'requirements'],
      queryFn: () => get<Backlog>(`${requirementsOf(key)}`),
    }),
  requirement: (key: string, number: string) =>
    queryOptions({
      queryKey: ['project', key, 'requirements', number],
      queryFn: () => get<Requirement>(`${requirementsOf(key)}/${id(number)}`),
    }),
  iterations: (key: string) =>
    queryOptions({
      queryKey: ['project', key, 'iterations'],
      queryFn: () => get<Iterations>(iterationsOf(key)),
    }),
  iteration: (key: string, number: string) =>
    queryOptions({
      queryKey: ['project', key, 'iterations', number],
      queryFn: () => get<Iteration>(`${iterationsOf(key)}/${id(number)}`),
    }),
  /** The effect of a change that nobody has submitted. It changes nothing. */
  impact: (key: string, number: number, change: object) =>
    queryOptions({
      queryKey: ['project', key, 'iterations', String(number), 'impact', JSON.stringify(change)],
      queryFn: () => post<Impact>(`${iterationsOf(key)}/${String(number)}/impact`, change),
      placeholderData: (before: Impact | undefined) => before,
      gcTime: 0,
    }),
  scopeApprovals: queryOptions({
    queryKey: ['scope-approvals'],
    queryFn: () => get<ScopeApproval[]>('/scope-approvals'),
  }),
  releases: (key: string) =>
    queryOptions({
      queryKey: ['project', key, 'releases'],
      queryFn: () => get<Releases>(releasesOf(key)),
    }),
  release: (key: string, number: string) =>
    queryOptions({
      queryKey: ['project', key, 'releases', number],
      queryFn: () => get<Release>(`${releasesOf(key)}/${id(number)}`),
    }),
  releaseApprovals: queryOptions({
    queryKey: ['release-approvals'],
    queryFn: () => get<ReleaseApprovals>('/release-approvals'),
  }),
  /** Not polled: a form takes its first entries from it. */
  workflowVersions: queryOptions({
    queryKey: ['workflow-versions'],
    queryFn: () => get<WorkflowVersions>('/workflow-versions'),
  }),
  workflowVersion: (name: string, version: string) =>
    queryOptions({
      queryKey: ['workflow-version', name, version],
      queryFn: () => get<WorkflowVersion>(`/workflow-versions/${id(name)}/${id(version)}`),
    }),
  workflowDrafts: queryOptions({
    queryKey: ['workflow-drafts'],
    queryFn: () => get<WorkflowDrafts>('/workflow-drafts'),
  }),
  /** Not renewed by itself: the form holds what somebody is writing. */
  workflowDraft: (name: string) =>
    queryOptions({
      queryKey: ['workflow-draft', name],
      queryFn: () => getIfAny<WorkflowDraft>(`/workflow-drafts/${id(name)}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
      gcTime: 0,
    }),
  /** Computed by the factory for the draft as it is stored, and asked for again after each save. */
  workflowCheck: (name: string, revision: number) =>
    queryOptions({
      queryKey: ['workflow-check', name, revision],
      queryFn: () => get<DraftCheck>(`/workflow-drafts/${id(name)}/check`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
    }),
  projectDraft: (key: string) =>
    queryOptions({
      queryKey: ['project-draft', key],
      queryFn: () => getIfAny<ProjectDraft>(`/project-drafts/${id(key)}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
      gcTime: 0,
    }),
  people: queryOptions({
    queryKey: ['people'],
    queryFn: () => get<Person[]>('/people'),
    refetchInterval: false,
  }),
  /** For a risk class, or for none if it is empty. */
  templates: (riskClass: string) =>
    queryOptions({
      queryKey: ['workflow-templates', riskClass],
      queryFn: () => get<WorkflowTemplates>(`/workflow-templates${riskClass === '' ? '' : `?class=${id(riskClass)}`}`),
      refetchInterval: false,
    }),
  /** What would keep these settings from being saved. It changes nothing. */
  projectChecks: (settings: object) =>
    queryOptions({
      queryKey: ['project-checks', JSON.stringify(settings)],
      queryFn: () => post<ProjectChecks>('/project-checks', settings),
      refetchInterval: false,
      gcTime: 0,
    }),
  runs: (search: string) =>
    queryOptions({
      queryKey: ['runs', search],
      queryFn: () => get<RunPage>(`/runs${search}`),
    }),
  /** Polled while the run goes on, and for a minute after it, as reports arrive late. It holds no content. */
  runTrace: (run: string) =>
    queryOptions({
      queryKey: ['run', run],
      queryFn: () => get<RunTrace>(`/runs/${id(run)}/trace`),
      refetchInterval: (query) => {
        const ended = query.state.data?.endedAt;
        return ended != null && Date.now() - Date.parse(ended) > SETTLED_MILLIS ? false : pollInterval(query);
      },
    }),
  runBudget: (run: string) =>
    queryOptions({
      queryKey: ['run', run, 'budget'],
      queryFn: () => get<RunBudget>(`/runs/${id(run)}/budget`),
      refetchInterval: false,
    }),
  /**
   * The content of one step. Each time it is asked for, the factory records who read it: so it is asked for only when a
   * step is opened, never again by itself, and forgotten when it is closed.
   */
  runStep: (run: string, kind: string, step: string) =>
    queryOptions({
      queryKey: ['run-step', run, kind, step],
      queryFn: () => get<StepContent>(`/runs/${id(run)}/steps/${kind.toLowerCase()}/${id(step)}`),
      refetchInterval: false,
      refetchOnWindowFocus: false,
      refetchOnReconnect: false,
      staleTime: Infinity,
      gcTime: 0,
    }),
  /**
   * The only large answer: it is not polled, and asked for again only when {@code about} differs, the run or gate
   * that the change belongs to. Null waits.
   */
  change: (workItem: string, about: string | null) =>
    queryOptions({
      queryKey: ['change', workItem, about],
      queryFn: about === null ? skipToken : () => getChange(workItem),
      refetchInterval: false,
      refetchOnWindowFocus: false,
      staleTime: Infinity,
      gcTime: 0,
      structuralSharing: false,
    }),
};

export function agentOf(role: string): string {
  return `/agents/${id(role)}`;
}

export function iterationsOf(project: string): string {
  return `/projects/${id(project)}/iterations`;
}

export function releasesOf(project: string): string {
  return `/projects/${id(project)}/releases`;
}

export function requirementsOf(project: string): string {
  return `/projects/${id(project)}/requirements`;
}

function part<T>(workItem: string, name: string) {
  return queryOptions({
    queryKey: ['work-item', workItem, name],
    queryFn: () => get<T>(`/work-items/${id(workItem)}/${name}`),
  });
}

function optionalPart<T>(workItem: string, name: string) {
  return queryOptions({
    queryKey: ['work-item', workItem, name],
    queryFn: () => getIfAny<T>(`/work-items/${id(workItem)}/${name}`),
  });
}

/**
 * Sends something to the API once, however often the button is pressed meanwhile, and then asks again for everything
 * that is shown: whether it was accepted or refused, the state may differ now. With {@code once}, nothing is sent after
 * it was accepted, for a page that then leads elsewhere.
 */
export function useSend<Input, Output>(
  path: (input: Input) => string,
  body: (input: Input) => unknown,
  {
    method = 'POST',
    once = false,
    accepted,
  }: {
    method?: 'POST' | 'PUT' | 'PATCH' | 'DELETE';
    once?: boolean;
    /** Runs when it was accepted, also if what sent it is no longer shown: the state may take the button away. */
    accepted?: (output: Output) => void;
  } = {},
) {
  const client = useQueryClient();
  const sending = useRef(false);
  const mutation = useMutation({
    mutationFn: (input: Input) => sendAndRead<Output>(method, path(input), body(input)),
    ...(accepted === undefined ? {} : { onSuccess: (output: Output) => { accepted(output); } }),
    onSettled: (_, error) => {
      sending.current = once && error === null;
      // Asking again for the content of a step would be recorded as another read.
      void client.invalidateQueries({
        predicate: (query) => query.queryKey[0] !== 'change' && query.queryKey[0] !== 'run-step',
      });
    },
  });
  return {
    pending: mutation.isPending,
    problem: mutation.error,
    forget: mutation.reset,
    send(input: Input, onAccepted?: (output: Output) => void) {
      if (sending.current) {
        return;
      }
      sending.current = true;
      mutation.mutate(input, onAccepted === undefined ? {} : { onSuccess: onAccepted });
    },
  };
}
