import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { iterationsOf, queries, useSend } from '../api/queries';
import type { Iteration } from '../api/types';
import { Card } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import { Chip, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { ProjectPath } from './Backlog';
import { DecideScope, ScopeDecisions } from './DecideScope';
import { CapacityUse, excessOf } from './IterationCapacity';
import { PlanFrame, Proposing, ScopeAndBacklog } from './IterationPlan';
import { CloseIteration, Report } from './IterationReport';
import requirements from './Requirements.module.css';
import { Changes, PrepareChange, type Proposed } from './ScopeChange';

export function IterationPage() {
  const { key = '', number = '' } = useParams();
  const iteration = useQuery(queries.iteration(key, number));
  if (iteration.data !== undefined) {
    return <Details key={`${key}/${number}`} project={key} iteration={iteration.data} />;
  }
  const unknown = iteration.error instanceof ApiProblem && [400, 404].includes(iteration.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such iteration' : 'Iteration'} />
      {unknown ? (
        <p>
          Go to the <Link to="/projects">projects</Link>.
        </p>
      ) : iteration.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={iteration.error} />
      )}
    </>
  );
}

function Details({ project, iteration }: { project: string; iteration: Iteration }) {
  const [proposed, setProposed] = useState<Proposed | null>(null);
  const may = (action: string) => iteration.actions.includes(action);
  const planned = iteration.startedAt === null;
  const running = iteration.status === 'ACTIVE';
  return (
    <>
      <PageHeader
        title={`Iteration ${String(iteration.number)}`}
        above={
          <>
            <ProjectPath project={project} /> / <Link to={`/projects/${project}/iterations`}>Iterations</Link> /{' '}
            {iteration.number}
          </>
        }
        below={
          <>
            {iteration.goal !== '' && (
              <p>
                <Untrusted text={iteration.goal} />
              </p>
            )}
            <div className={ui.chips}>
              <Status kind="iteration" value={iteration.status} />
              {iteration.workflow !== null && <Chip>{iteration.workflow}</Chip>}
              <Times iteration={iteration} />
            </div>
          </>
        }
      >
        <Steps project={project} iteration={iteration} />
      </PageHeader>
      {planned && iteration.obstacle !== null && (
        <p className={ui.notice}>
          It cannot start: <Untrusted text={iteration.obstacle} />.
        </p>
      )}
      {iteration.excess.length > 0 && (
        <p role="status" className={ui.problem}>
          The scope does not fit the capacity. {iteration.excess.map(excessOf).join('. ')}.
          {planned && ' It cannot be submitted or started until it fits.'}
        </p>
      )}
      {iteration.repositoriesWithoutPullRequests.length > 0 && (
        <p className={ui.notice}>
          The factory opens no pull requests for {iteration.repositoriesWithoutPullRequests.join(', ')}: work there is
          done once its last stage has passed.
        </p>
      )}
      {may('CLOSE') && <CloseIteration project={project} iteration={iteration} />}
      <Changes project={project} iteration={iteration} />
      {proposed !== null && may('CHANGE_SCOPE') && (
        <PrepareChange
          key={`${String(proposed.requirement)}/${String(proposed.version)}`}
          project={project}
          iteration={iteration}
          proposed={proposed}
          onClose={() => {
            setProposed(null);
          }}
        />
      )}
      <div className={ui.columns}>
        <div className={ui.main}>
          {planned && <Approval project={project} iteration={iteration} />}
          {(planned || running) && (
            <ScopeAndBacklog
              project={project}
              iteration={iteration}
              propose={may('CHANGE_SCOPE') ? setProposed : null}
            />
          )}
          {iteration.work.length > 0 && iteration.status !== 'CLOSED' && <Work iteration={iteration} />}
          {iteration.report !== null && (
            <Report project={project} report={iteration.report} status={iteration.status} />
          )}
        </div>
        <div className={ui.side}>
          <Card title="Use of the capacity">
            <CapacityUse capacity={iteration.capacity} use={iteration.use} />
          </Card>
          {may('CHANGE') && <PlanFrame project={project} iteration={iteration} />}
          {planned && <Proposing project={project} iteration={iteration} />}
        </div>
      </div>
    </>
  );
}

function Times({ iteration }: { iteration: Iteration }) {
  return (
    <span className={ui.muted}>
      {iteration.startedAt === null || iteration.endsAt === null ? (
        plural(iteration.weeks, 'week')
      ) : (
        <>
          Started <Moment at={iteration.startedAt} />
          {iteration.endedAt === null ? (
            <>
              , time until <Moment at={iteration.endsAt} />
            </>
          ) : (
            <>
              , ended <Moment at={iteration.endedAt} />
            </>
          )}
          {iteration.closedAt !== null && (
            <>
              , closed <Moment at={iteration.closedAt} />
            </>
          )}
        </>
      )}
    </span>
  );
}

/** Submit, start and end: one step of the iteration to the next. */
function Steps({ project, iteration }: { project: string; iteration: Iteration }) {
  const [ending, setEnding] = useState(false);
  const step = useSend<{ step: string; revision?: number }, Iteration>(
    (input) => `${iterationsOf(project)}/${String(iteration.number)}/${input.step}`,
    ({ revision }) => (revision === undefined ? undefined : { revision }),
  );
  const may = (action: string) => iteration.actions.includes(action);
  return (
    <div className={ui.stack}>
      <div className={ui.actions}>
        {may('SUBMIT') && (
          <button
            type="button"
            className={ui.primary}
            disabled={step.pending}
            onClick={() => {
              step.send({ step: 'submit', revision: iteration.revision });
            }}
          >
            Submit the scope for approval
          </button>
        )}
        {may('START') && (
          <button
            type="button"
            className={ui.primary}
            disabled={step.pending}
            onClick={() => {
              step.send({ step: 'start' });
            }}
          >
            Start the iteration
          </button>
        )}
        {may('END') && (
          <button
            type="button"
            className={ui.button}
            disabled={step.pending}
            onClick={() => {
              step.forget();
              setEnding(true);
            }}
          >
            End it now
          </button>
        )}
      </div>
      {!ending && <Problem error={step.problem} doing="Nothing was changed." />}
      {ending && (
        <Dialog
          title="End this iteration now?"
          onClose={() => {
            setEnding(false);
          }}
        >
          <div className={ui.stack}>
            <p>
              Work that runs goes on, and no further work of it starts. Then somebody decides about each unfinished
              requirement and closes it.
            </p>
            <Problem error={step.problem} doing="It was not ended." />
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.primary}
                disabled={step.pending || !may('END')}
                onClick={() => {
                  step.send({ step: 'end' }, () => {
                    setEnding(false);
                  });
                }}
              >
                End the iteration
              </button>
              <button
                type="button"
                className={ui.button}
                onClick={() => {
                  setEnding(false);
                }}
              >
                Let it go on
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  );
}

function Approval({ project, iteration }: { project: string; iteration: Iteration }) {
  const { approval } = iteration;
  if (approval.requiredRoles.length === 0) {
    return (
      <Card title="Approval of the scope">
        <p>The workflow asks nobody: it starts when a person starts it.</p>
      </Card>
    );
  }
  return (
    <Card title="Approval of the scope" waiting={approval.decidable.length > 0}>
      <div className={ui.stack}>
        <p>
          Needs {approval.requiredRoles.join(' and ')}
          {approval.missingRoles.length === 0
            ? '. Everybody has approved.'
            : `. Missing: ${approval.missingRoles.join(' and ')}.`}
        </p>
        {approval.submittedBy !== null && approval.submittedAt !== null && (
          <p className={ui.muted}>
            Submitted by {approval.submittedBy}, <Moment at={approval.submittedAt} />
          </p>
        )}
        {approval.outdated && (
          <p className={ui.notice}>
            The scope is another one than was submitted, so earlier approvals do not count. It must be submitted again.
          </p>
        )}
        <ScopeDecisions decisions={approval.decisions} />
        {approval.reason !== null && <p className={ui.notice}>{approval.reason}.</p>}
        <DecideScope
          project={project}
          iteration={iteration.number}
          digest={approval.digest}
          decidable={approval.decidable}
          missing={approval.missingRoles}
          needsSignature={approval.needsSignature}
        />
      </div>
    </Card>
  );
}

function Work({ iteration }: { iteration: Iteration }) {
  return (
    <Card title="Work items">
      <ul className={ui.list}>
        {iteration.work.map((work) => (
          <li key={work.id} className={requirements.item}>
            <div className={requirements.what}>
              <Link to={`/work-items/${work.id}`} className={requirements.title}>
                <Untrusted text={work.title} />
              </Link>
              <p className={ui.muted}>
                For {work.criteria.join(', ')}
                {work.iteration !== iteration.number &&
                  work.iteration !== null &&
                  `, started in iteration ${String(work.iteration)}`}
              </p>
            </div>
            <div className={ui.chips}>
              <Status kind="workItem" value={work.status} />
              {work.pullRequest !== null && (
                <OutsideLink url={work.pullRequest.url}>
                  Pull request {work.pullRequest.number === null ? '' : `#${String(work.pullRequest.number)}`}
                </OutsideLink>
              )}
            </div>
          </li>
        ))}
      </ul>
    </Card>
  );
}
