import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { Link } from 'react-router';
import { iterationsOf, queries, useSend } from '../api/queries';
import type { Impact, Iteration, ScopeChange, Use } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural, usd } from '../components/values';
import { DecideScope, ScopeDecisions } from './DecideScope';
import { excessOf, hours } from './IterationCapacity';
import styles from './Iterations.module.css';

export interface Proposed {
  requirement: number;
  title: string;
  /** Null to take it out. */
  version: number | null;
  /** The one that applies now, or null if it is not in the scope. */
  from: number | null;
}

function nameOf(from: number | null, to: number | null, requirement: number): string {
  return to === null
    ? `Take requirement ${String(requirement)} out`
    : from === null
      ? `Add requirement ${String(requirement)} in version ${String(to)}`
      : `Requirement ${String(requirement)}: version ${String(to)} instead of ${String(from)}`;
}

/** What a change would do, and what it needs before somebody can submit it. */
export function PrepareChange({
  project,
  iteration,
  proposed,
  onClose,
}: {
  project: string;
  iteration: Iteration;
  proposed: Proposed;
  onClose: () => void;
}) {
  const [cancels, setCancels] = useState<Record<string, boolean>>({});
  const change = {
    requirement: proposed.requirement,
    version: proposed.version,
    work: Object.entries(cancels).map(([workItem, cancel]) => ({ workItem, cancel })),
  };
  const found = useQuery(queries.impact(project, iteration.number, change));
  const submit = useSend<object, Iteration>(
    () => `${iterationsOf(project)}/${String(iteration.number)}/changes`,
    (body) => body,
  );
  const impact = found.data;
  const replaces = iteration.changes.find(
    ({ status, requirement }) => status === 'SUBMITTED' && requirement.number === proposed.requirement,
  );
  const ready =
    impact !== undefined &&
    !found.isPlaceholderData &&
    found.error === null &&
    impact.undecided.length === 0 &&
    impact.excess.length === 0;
  return (
    <Card title={nameOf(proposed.from, proposed.version, proposed.requirement)}>
      <div className={ui.stack}>
        <p>
          <Untrusted text={proposed.title} />
        </p>
        {found.error !== null && <Problem error={found.error} />}
        {impact === undefined
          ? found.error === null && <p role="status">Finding out what it affects…</p>
          : (
            <ImpactText
              impact={impact}
              decide={(workItem, cancel) => {
                submit.forget();
                setCancels((current) => ({ ...current, [workItem]: cancel }));
              }}
            />
          )}
        {replaces !== undefined && (
          <p className={ui.notice}>It replaces change {replaces.id}, which waits for approval.</p>
        )}
        <Problem error={submit.problem} doing="The change was not submitted." />
        {impact !== undefined && impact.undecided.length > 0 && (
          <p className={ui.muted}>First say for each work item whether it goes on.</p>
        )}
        <p className={ui.muted}>
          Until it is approved, the scope stays as it is. If the workflow names nobody who approves changes, it is applied
          at once.
        </p>
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.primary}
            disabled={!ready || submit.pending}
            onClick={() => {
              submit.send({ ...change, digest: (impact as Impact).digest }, onClose);
            }}
          >
            {submit.pending ? 'Submitting…' : 'Submit the change'}
          </button>
          <button type="button" className={ui.button} onClick={onClose}>
            Leave the scope as it is
          </button>
        </div>
      </div>
    </Card>
  );
}

function ImpactText({
  impact,
  decide,
}: {
  impact: Impact;
  /** Only while the change is prepared. */
  decide?: (workItem: string, cancel: boolean) => void;
}) {
  const id = useId();
  return (
    <div className={ui.stack}>
      {impact.criteria.length > 0 && (
        <div>
          <h3>Criteria</h3>
          <ul className={ui.list}>
            {impact.criteria.map((criterion) => (
              <li key={criterion.id}>
                <span className={ui.chips}>
                  <strong className={ui.code}>{criterion.id}</strong>
                  <Status kind="criterionChange" value={criterion.kind} />
                </span>
                {criterion.kind === 'UNCHANGED' ? (
                  <Untrusted text={criterion.now ?? ''} />
                ) : (
                  <>
                    {criterion.before !== null && (
                      <p>
                        Before: <Untrusted text={criterion.before} />
                      </p>
                    )}
                    {criterion.now !== null && (
                      <p>
                        Now: <Untrusted text={criterion.now} />
                      </p>
                    )}
                  </>
                )}
                {criterion.tests.length > 0 && (
                  <p className={ui.muted}>
                    Tests: <Untrusted text={criterion.tests.join(', ')} />
                  </p>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}
      <div>
        <h3>Work that it affects</h3>
        {impact.work.length === 0 ? (
          <p>None.</p>
        ) : (
          <ul className={ui.list}>
            {impact.work.map((work) => (
              <li key={work.id}>
                <span className={ui.chips}>
                  <Link to={`/work-items/${work.id}`}>
                    <Untrusted text={work.title} />
                  </Link>
                  <Status kind="workItem" value={work.status} />
                </span>
                <p className={ui.muted}>
                  For {work.criteria.join(', ')}
                  {work.tests.length > 0 && (
                    <>
                      . Tests: <Untrusted text={work.tests.join(', ')} />
                    </>
                  )}
                </p>
                {!work.live ? null : decide === undefined ? (
                  <p>{work.cancel === true ? 'It is cancelled, and an open pull request of it is closed.' : 'It goes on.'}</p>
                ) : (
                  <fieldset className={styles.decision}>
                    <legend>
                      <Untrusted text={work.title} />
                    </legend>
                    {[false, true].map((cancel) => (
                      <label key={String(cancel)} className={styles.choice}>
                        <input
                          type="radio"
                          name={`${id}-${work.id}`}
                          checked={work.cancel === cancel}
                          onChange={() => {
                            decide(work.id, cancel);
                          }}
                        />
                        {cancel ? 'Cancel it, and close an open pull request of it' : 'Let it go on'}
                      </label>
                    ))}
                  </fieldset>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
      <div>
        <h3>Work that it adds</h3>
        {impact.added.length === 0 ? (
          <p>None.</p>
        ) : (
          <ul className={ui.list}>
            {impact.added.map((slice) => (
              <li key={slice.id}>
                <strong className={ui.code}>{slice.id}</strong> <Untrusted text={slice.title} />, for{' '}
                {slice.criteria.join(', ')}
              </li>
            ))}
          </ul>
        )}
      </div>
      <p>
        Effort: {effort(impact.after)}, and {effort(impact.before)} before.
      </p>
      {impact.excess.length > 0 && (
        <p className={ui.problem}>It does not fit the capacity. {impact.excess.map(excessOf).join('. ')}.</p>
      )}
    </div>
  );
}

function effort(use: Use): string {
  return `${plural(use.workItems, 'work item')}, ${hours(use.reviewHours)} of review and ${usd(use.costUsd)}`;
}

/** The changes of a scope, those that wait first. */
export function Changes({ project, iteration }: { project: string; iteration: Iteration }) {
  const open = iteration.changes.filter(({ status }) => status === 'SUBMITTED');
  const decided = iteration.changes.filter(({ status }) => status !== 'SUBMITTED');
  return (
    <>
      {open.map((change) => (
        <Card
          key={change.id}
          title={`Change ${String(change.id)}: ${nameOf(change.from, change.to, change.requirement.number)}`}
          waiting={change.decidable.length > 0}
        >
          <OpenChange project={project} iteration={iteration.number} change={change} />
        </Card>
      ))}
      {decided.length > 0 && (
        <Card title="Decided changes">
          <ul className={ui.list}>
            {decided.map((change) => (
              <li key={change.id}>
                <span className={ui.chips}>
                  <strong>{nameOf(change.from, change.to, change.requirement.number)}</strong>
                  <Status kind="scopeChange" value={change.status} />
                </span>
                <p className={ui.muted}>
                  Submitted by {change.submittedBy}, <Moment at={change.submittedAt} />
                </p>
                <ScopeDecisions decisions={change.decisions} />
              </li>
            ))}
          </ul>
        </Card>
      )}
    </>
  );
}

function OpenChange({ project, iteration, change }: { project: string; iteration: number; change: ScopeChange }) {
  return (
    <div className={ui.stack}>
      <p>
        <Untrusted text={change.requirement.title} />
      </p>
      <p className={ui.muted}>
        Submitted by {change.submittedBy}, <Moment at={change.submittedAt} />.{' '}
        {change.from === null
          ? 'Until it is approved, the requirement is not in the scope.'
          : `Until it is approved, version ${String(change.from)} applies.`}
      </p>
      {change.impact !== null && <ImpactText impact={change.impact} />}
      {change.problem !== null && (
        <p className={ui.problem}>
          It cannot be approved: <Untrusted text={change.problem} />.
        </p>
      )}
      <ScopeDecisions decisions={change.decisions} />
      <p>Approval missing: {change.missingRoles.join(' and ')}.</p>
      {change.reason !== null && <p className={ui.notice}>{change.reason}.</p>}
      <DecideScope
        project={project}
        iteration={iteration}
        change={change.id}
        digest={change.digest}
        decidable={change.decidable}
        missing={change.missingRoles}
        problem={change.problem}
        needsSignature={change.needsSignature}
      />
    </div>
  );
}
