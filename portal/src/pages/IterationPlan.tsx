import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { Link } from 'react-router';
import { iterationsOf, queries, useSend } from '../api/queries';
import type { Commitment, Iteration, Proposal } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { Chip, Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Elapsed, Moment, Money, plural } from '../components/values';
import styles from './Iterations.module.css';
import requirements from './Requirements.module.css';
import type { Proposed } from './ScopeChange';

/** Changes a part of the plan. The API takes the whole of it, with the revision that was read. */
function useChange(project: string, iteration: Iteration) {
  const change = useSend<object, Iteration>(
    () => `${iterationsOf(project)}/${String(iteration.number)}`,
    (body) => body,
    { method: 'PUT' },
  );
  return {
    ...change,
    send(changes: Partial<Pick<Iteration, 'goal' | 'weeks' | 'capacity'>> & { commitments?: Committed[] }) {
      change.send({
        revision: iteration.revision,
        goal: iteration.goal,
        weeks: iteration.weeks,
        capacity: iteration.capacity,
        commitments: committed(iteration),
        ...changes,
      });
    },
  };
}

interface Committed {
  requirement: number;
  version: number;
}

function committed(iteration: Iteration): Committed[] {
  return iteration.commitments.map(({ requirement, version }) => ({ requirement: requirement.number, version }));
}

/** Goal, length and capacity. */
export function PlanFrame({ project, iteration }: { project: string; iteration: Iteration }) {
  const { goal, weeks, capacity } = iteration;
  // Filled again only if somebody changes one of these, and not with each change of the scope.
  return (
    <Card title="Goal and capacity">
      <FrameForm key={JSON.stringify([goal, weeks, capacity])} project={project} iteration={iteration} />
    </Card>
  );
}

const FIELDS = [
  { name: 'weeks', label: 'Weeks', whole: true },
  { name: 'reviewHours', label: 'Review time in hours', whole: false },
  { name: 'agentBudgetUsd', label: 'Agent budget in dollars', whole: false },
  { name: 'reviewMinutesPerWorkItem', label: 'Review minutes for each work item', whole: true },
  { name: 'costPerWorkItemUsd', label: 'Dollars for each work item', whole: false },
] as const;

function FrameForm({ project, iteration }: { project: string; iteration: Iteration }) {
  const id = useId();
  const change = useChange(project, iteration);
  const { capacity } = iteration;
  const [goal, setGoal] = useState(iteration.goal);
  const [numbers, setNumbers] = useState<Record<string, string>>(() => ({
    weeks: String(iteration.weeks),
    reviewHours: String(capacity.reviewHours),
    agentBudgetUsd: String(capacity.agentBudgetUsd),
    reviewMinutesPerWorkItem: String(capacity.reviewMinutesPerWorkItem),
    costPerWorkItemUsd: String(capacity.costPerWorkItemUsd),
  }));
  const text = (name: string) => (numbers[name] ?? '').trim();
  const readable = (name: string, whole: boolean) => (whole ? /^\d+$/ : /^\d+(\.\d+)?$/).test(text(name));
  return (
    <form
      className={ui.form}
      noValidate
      onSubmit={(event) => {
        event.preventDefault();
        const wrong = FIELDS.find(({ name, whole }) => !readable(name, whole));
        if (wrong !== undefined) {
          document.getElementById(`${id}-${wrong.name}`)?.focus();
          return;
        }
        change.send({
          goal: goal.trim(),
          weeks: Number(text('weeks')),
          capacity: {
            reviewHours: Number(text('reviewHours')),
            agentBudgetUsd: Number(text('agentBudgetUsd')),
            reviewMinutesPerWorkItem: Number(text('reviewMinutesPerWorkItem')),
            costPerWorkItemUsd: Number(text('costPerWorkItemUsd')),
          },
        });
      }}
    >
      <div className={ui.field}>
        <label htmlFor={`${id}-goal`}>Goal</label>
        <input
          id={`${id}-goal`}
          value={goal}
          autoComplete="off"
          onChange={(event) => {
            setGoal(event.target.value);
          }}
        />
      </div>
      <div className={styles.numbers}>
        {FIELDS.map(({ name, label, whole }) => (
          <div key={name} className={ui.field}>
            <label htmlFor={`${id}-${name}`}>{label}</label>
            <input
              id={`${id}-${name}`}
              value={numbers[name]}
              inputMode={whole ? 'numeric' : 'decimal'}
              autoComplete="off"
              aria-invalid={!readable(name, whole)}
              aria-describedby={`${id}-${name}-wrong`}
              onChange={(event) => {
                setNumbers({ ...numbers, [name]: event.target.value });
              }}
            />
            <span id={`${id}-${name}-wrong`} className={ui.wrong}>
              {!readable(name, whole) && (whole ? 'Enter a whole number.' : 'Enter a number, such as 12.5.')}
            </span>
          </div>
        ))}
      </div>
      {iteration.status === 'SUBMITTED' && (
        <p className={ui.muted}>A change needs the approval of the scope once more.</p>
      )}
      <Problem error={change.problem} doing="Nothing was changed." />
      <div className={ui.actions}>
        <button type="submit" className={ui.button} disabled={change.pending}>
          {change.pending ? 'Saving…' : 'Save goal and capacity'}
        </button>
      </div>
    </form>
  );
}

/**
 * The committed requirements, and next to them the rest of the backlog. A plan changes at once; {@code propose} begins
 * a change of a scope that is active. Without either, they are only shown.
 */
export function ScopeAndBacklog({
  project,
  iteration,
  propose,
}: {
  project: string;
  iteration: Iteration;
  propose: ((proposed: Proposed) => void) | null;
}) {
  const plan = useChange(project, iteration);
  const planning = iteration.actions.includes('CHANGE');
  const changing = planning || propose !== null;
  const backlog = useQuery({ ...queries.requirements(project), enabled: changing });
  const inScope = new Set(iteration.commitments.map(({ requirement }) => requirement.number));

  function commit(requirement: number, title: string, version: number | null) {
    const current = iteration.commitments.find((one) => one.requirement.number === requirement);
    if (planning) {
      const others = committed(iteration).filter((one) => one.requirement !== requirement);
      plan.send({ commitments: version === null ? others : [...others, { requirement, version }] });
    } else {
      propose?.({ requirement, title, version, from: current?.version ?? null });
    }
  }

  return (
    <>
      <Problem error={plan.problem} doing="The scope was not changed." />
      <div className={styles.planning}>
        <Card title="Scope">
          {iteration.commitments.length === 0 ? (
            <p>No requirement is in it yet.</p>
          ) : (
            <ul className={ui.list}>
              {iteration.commitments.map((commitment) => (
                <li key={commitment.requirement.number}>
                  <div className={ui.stack}>
                    <InScope project={project} commitment={commitment} planned={iteration.startedAt === null} />
                    {changing && (
                      <div className={ui.actions}>
                        {commitment.latest > commitment.version && (
                          <button
                            type="button"
                            className={ui.button}
                            disabled={plan.pending}
                            onClick={() => {
                              commit(commitment.requirement.number, commitment.requirement.title, commitment.latest);
                            }}
                          >
                            {planning ? 'Take' : 'See what changes with'} version {commitment.latest} of{' '}
                            {commitment.requirement.number}
                          </button>
                        )}
                        <button
                          type="button"
                          className={ui.button}
                          disabled={plan.pending}
                          onClick={() => {
                            commit(commitment.requirement.number, commitment.requirement.title, null);
                          }}
                        >
                          Take {commitment.requirement.number} out
                        </button>
                      </div>
                    )}
                  </div>
                </li>
              ))}
            </ul>
          )}
          {iteration.removed.length > 0 && (
            <p className={ui.muted}>
              Taken out:{' '}
              {iteration.removed.map(({ requirement, by }) => `${String(requirement)} by ${by}`).join(', ')}. A proposal
              does not add them again.
            </p>
          )}
        </Card>
        {changing && (
          <Card title="Backlog">
            <Loaded query={backlog}>
              {(data) => {
                const rest = data.requirements.filter(
                  ({ number, level, status }) => level !== 'epic' && status !== 'DELIVERED' && status !== 'DEPLOYED' && !inScope.has(number),
                );
                return rest.length === 0 ? (
                  <p>Nothing else is open.</p>
                ) : (
                  <ul className={ui.list}>
                    {rest.map((requirement) => (
                      <li key={requirement.number}>
                        <div className={ui.stack}>
                          <Link
                            to={`/projects/${project}/requirements/${String(requirement.number)}`}
                            className={requirements.title}
                          >
                            {requirement.number}: <Untrusted text={requirement.title} />
                          </Link>
                          <p className={ui.muted}>
                            {requirement.priority === null
                              ? 'No priority'
                              : `Priority ${String(requirement.priority)}`}
                            {' · '}
                            {requirement.estimate === null ? (
                              <Missing why="Not estimated: counts as one work item" />
                            ) : (
                              plural(requirement.estimate, 'work item')
                            )}
                          </p>
                          <div className={ui.actions}>
                            <button
                              type="button"
                              className={ui.button}
                              disabled={plan.pending}
                              onClick={() => {
                                commit(requirement.number, requirement.title, requirement.version);
                              }}
                            >
                              Add {requirement.number}
                            </button>
                          </div>
                        </div>
                      </li>
                    ))}
                  </ul>
                );
              }}
            </Loaded>
          </Card>
        )}
      </div>
    </>
  );
}

function InScope({
  project,
  commitment,
  planned,
}: {
  project: string;
  commitment: Commitment;
  /** Whether nothing of it has started. */
  planned: boolean;
}) {
  const { requirement, version, latest, pieces } = commitment;
  const waiting = pieces.filter(({ workItem }) => workItem === null);
  return (
    <div className={ui.stack}>
      <div className={ui.chips}>
        <Link to={`/projects/${project}/requirements/${String(requirement.number)}`} className={requirements.title}>
          {requirement.number}: <Untrusted text={requirement.title} />
        </Link>
        <Chip>Version {version}</Chip>
        {commitment.carriedOver && <Chip tone="purple">Carried over</Chip>}
        {!planned && <Status kind="requirement" value={requirement.status} />}
      </div>
      <p className={ui.muted}>
        {commitment.chosenBy === null
          ? commitment.carriedOver
            ? 'Not finished before'
            : 'Proposed by the factory'
          : `Chosen by ${commitment.chosenBy}`}
        {' · '}
        {plural(commitment.left, 'work item')} to do
        {commitment.open.length > 0 && ` · open: ${commitment.open.join(', ')}`}
      </p>
      {waiting.length > 0 && (
        <details>
          <summary>{plural(waiting.length, 'work item')} not started</summary>
          <ul className={ui.list}>
            {waiting.map(({ slice, waitsFor }) => (
              <li key={slice.id}>
                <strong className={ui.code}>{slice.id}</strong> <Untrusted text={slice.title} />, for{' '}
                {slice.criteria.join(', ')}
                {waitsFor.length > 0 && `. Waits for ${waitsFor.join(', ')}`}
              </li>
            ))}
          </ul>
        </details>
      )}
      {latest > version && (
        <p className={ui.notice}>
          Version {latest} waits in the backlog. Version {version} applies here.
        </p>
      )}
      {commitment.unfinishedDependencies.length > 0 && (
        <p className={ui.muted}>Waits for {commitment.unfinishedDependencies.join(', ')}.</p>
      )}
      {commitment.obstacle !== null && (
        <p className={ui.problem}>
          <Untrusted text={commitment.obstacle} />.
        </p>
      )}
    </div>
  );
}

/** Asking an agent for a scope, and what it answered. People can go on with the plan meanwhile. */
export function Proposing({ project, iteration }: { project: string; iteration: Iteration }) {
  const ask = useSend<undefined, Iteration>(
    () => `${iterationsOf(project)}/${String(iteration.number)}/proposals`,
    () => undefined,
  );
  const { proposal } = iteration;
  const may = iteration.actions.includes('PROPOSE');
  const needsGoal = iteration.actions.includes('CHANGE') && iteration.status === 'PLANNED' && iteration.goal === '';
  if (proposal === null && !may && !needsGoal) {
    return null;
  }
  return (
    <Card title="Proposal of an agent">
      <div className={ui.stack}>
        <div role="status">
          {proposal?.status === 'RUNNING' && (
            <p>
              <strong>An agent plans</strong>, since <Elapsed since={proposal.requestedAt} />. You can go on with the
              plan: what you choose meanwhile stays.
            </p>
          )}
        </div>
        {proposal !== null && proposal.status !== 'RUNNING' && <Answered project={project} proposal={proposal} />}
        {needsGoal && <p>An agent can propose the scope once the iteration has a goal.</p>}
        {may && (
          <>
            <p className={ui.muted}>
              It judges what serves the goal and splits it. The factory then fills the capacity by priority and
              dependencies. What people chose or took out stays so. It costs money, as every run.
            </p>
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.button}
                disabled={ask.pending}
                onClick={() => {
                  ask.send(undefined);
                }}
              >
                {ask.pending ? 'Asking…' : proposal === null ? 'Ask for a proposal' : 'Ask for another proposal'}
              </button>
            </div>
          </>
        )}
        <Problem error={ask.problem} doing="No agent was asked." />
      </div>
    </Card>
  );
}

const AGENT = 'iteration-planner';

function Answered({ project, proposal }: { project: string; proposal: Proposal }) {
  const link = (number: number, title?: string) => (
    <Link to={`/projects/${project}/requirements/${String(number)}`}>
      {number}
      {title !== undefined && (
        <>
          : <Untrusted text={title} />
        </>
      )}
    </Link>
  );
  return (
    <>
      <div className={ui.chips}>
        <Status kind="proposal" value={proposal.status} />
        <span className={ui.muted}>
          Asked by {proposal.requestedBy}, <Moment at={proposal.requestedAt} /> · all proposals cost{' '}
          <Money cost={proposal.cost} none="nothing yet" />
        </span>
      </div>
      {proposal.reason !== null && (
        <p className={ui.notice}>
          The scope stayed as it was: <Untrusted text={proposal.reason} />
        </p>
      )}
      {proposal.served.length > 0 && (
        <div>
          <h3>Serves the goal</h3>
          <ul className={ui.list}>
            {proposal.served.map(({ requirement, reason }) => (
              <li key={requirement}>
                {link(requirement)}
                <Words text={reason} agent={AGENT} />
              </li>
            ))}
          </ul>
        </div>
      )}
      {proposal.deferred.length > 0 && (
        <div>
          <h3>Left out</h3>
          <ul className={ui.list}>
            {proposal.deferred.map(({ requirement, title, reason, dependency, text }) => (
              <li key={requirement}>
                {link(requirement, title)}
                <p>{whyLeftOut(reason, dependency)}</p>
                {text !== null && <Words text={text} agent={AGENT} />}
              </li>
            ))}
          </ul>
        </div>
      )}
    </>
  );
}

function whyLeftOut(reason: string, dependency: number | null): string {
  switch (reason) {
    case 'GOAL':
      return 'It does not serve the goal.';
    case 'DEPENDENCY':
      return `It depends on ${dependency === null ? 'another requirement' : `requirement ${String(dependency)}`}, which is not ready.`;
    case 'REVIEW_TIME':
      return 'There is too little review time left for it.';
    case 'AGENT_BUDGET':
      return 'There is too little agent budget left for it.';
    case 'NOT_READY':
      return 'It cannot start yet.';
    case 'NOT_JUDGED':
      return 'The agent did not look at it: it gets a limited number of requirements, by priority.';
    default:
      return reason;
  }
}
