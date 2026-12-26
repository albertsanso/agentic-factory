import { useQuery } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { Link, useNavigate, useParams, useSearchParams } from 'react-router';
import { getFile } from '../api/client';
import { queries } from '../api/queries';
import type { RunAttempt, RunStep, RunTrace } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { duration, Moment, Money, plural, usd } from '../components/values';
import { PageHeader } from '../shell/Page';
import { replaysRuns, useSession } from '../shell/session';
import { Decide } from './AgentActions';
import { RunId } from './RunId';
import { KINDS, StepDetail } from './RunStep';
import styles from './Runs.module.css';

export function RunDetail() {
  const { id = '' } = useParams();
  const trace = useQuery(queries.runTrace(id));
  return (
    <>
      {trace.data === undefined && <PageHeader title="Run" />}
      <Loaded query={trace}>{(data) => <Trace key={data.runId} trace={data} />}</Loaded>
    </>
  );
}

function Trace({ trace }: { trace: RunTrace }) {
  const [address, setAddress] = useSearchParams();
  const [policyOnly, setPolicyOnly] = useState(false);
  const title = `${trace.agentRole} ${trace.agentVersion} · ${trace.stage}`;
  const steps = [...trace.attempts.flatMap((attempt) => attempt.steps), ...trace.unknownAttempt];
  // In the address, so that it can be shared. Nothing is selected by itself: opening a step is recorded.
  const wanted = address.get('step');
  const selected = steps.find((step) => keyOf(step) === wanted);

  function select(step: RunStep) {
    const next = new URLSearchParams(address);
    next.set('step', keyOf(step));
    setAddress(next, { replace: true });
  }

  return (
    <>
      <PageHeader
        title={title}
        above={
          <>
            <Link to="/runs">Agent runs</Link> / <span className={ui.code}>{trace.runId}</span>
          </>
        }
        below={
          <div className={ui.chips}>
            <Status kind="run" value={trace.status} />
            <Status kind="purpose" value={trace.purpose} />
          </div>
        }
      >
        <Actions trace={trace} />
      </PageHeader>
      <Belongs trace={trace} />
      {trace.failureReason !== null && (
        <p className={ui.notice}>
          Failed: <Untrusted text={trace.failureReason} />
        </p>
      )}
      <Card title="What it used">
        <Totals trace={trace} />
      </Card>
      <div className={ui.columns}>
        <div className={ui.main}>
          <Card title="Steps">
            <label>
              <input
                type="checkbox"
                checked={policyOnly}
                onChange={(event) => {
                  setPolicyOnly(event.target.checked);
                }}
              />{' '}
              Only policy steps
            </label>
            <p className={ui.muted}>Opening a step is recorded in the audit journal with your name.</p>
            {trace.attempts.length === 0 && <Missing why="No agent has started yet." />}
            {trace.attempts.map((attempt) => (
              <Attempt
                key={attempt.attempt}
                attempt={attempt}
                policyOnly={policyOnly}
                selected={selected}
                select={select}
              />
            ))}
            {trace.unknownAttempt.length > 0 && (
              <section aria-label="Attempt not known">
                <h3>Attempt not known</h3>
                <p className={ui.muted}>Nothing says to which attempt these calls belong.</p>
                <Steps steps={trace.unknownAttempt} policyOnly={policyOnly} selected={selected} select={select} />
              </section>
            )}
          </Card>
        </div>
        <div className={ui.side}>
          <Card title="Selected step">
            {selected !== undefined ? (
              <StepDetail key={keyOf(selected)} run={trace.runId} step={selected} steps={steps} />
            ) : (
              <Missing why={wanted === null ? 'No step is selected.' : 'There is no such step.'} />
            )}
          </Card>
          {trace.replays.length > 0 && (
            <Card title="Replays of this run">
              <ul className={ui.list}>
                {trace.replays.map((replay) => (
                  <li key={replay.runId} className={ui.row}>
                    <span>
                      <RunId id={replay.runId} link />
                      <br />
                      <span className={ui.muted}>
                        By {replay.requestedBy}, <Moment at={replay.requestedAt} />
                      </span>
                    </span>
                    <Status kind="run" value={replay.status} />
                  </li>
                ))}
              </ul>
              <p className={ui.muted}>A replay is no proof: the model may answer differently each time.</p>
            </Card>
          )}
        </div>
      </div>
    </>
  );
}

function keyOf(step: RunStep): string {
  return `${step.kind}:${step.id}`;
}

/** What the run belongs to. */
function Belongs({ trace }: { trace: RunTrace }) {
  return (
    <p>
      {trace.repository === '' ? 'No repository' : trace.repository}
      {trace.task !== null && `, task ${trace.task}`}.{' '}
      {trace.workItemId !== null && (
        <>
          Work of <Link to={`/work-items/${trace.workItemId}`}>work item {trace.workItemId}</Link>.
        </>
      )}
      {trace.replayOf !== null && (
        <>
          A replay of run <RunId id={trace.replayOf} link />. Nothing of it reaches the work item, and the model may
          answer differently.
        </>
      )}
      {trace.replayOf === null && trace.subjectId !== null && (
        <>
          {trace.purpose === 'TRIAL' ? 'A trial of an evaluation' : 'A proposal of the scope of an iteration'},{' '}
          <span className={ui.code}>{trace.subjectId}</span>.
        </>
      )}
    </p>
  );
}

function Totals({ trace }: { trace: RunTrace }) {
  const budget = useQuery(queries.runBudget(trace.runId));
  const { totals } = trace;
  return (
    <dl className={styles.figures}>
      <Figure name="Duration">
        {totals.durationMillis === null ? <Missing why="Not known" /> : duration(totals.durationMillis / 1000)}
      </Figure>
      <Figure name="Tokens in">{totals.inputTokens}</Figure>
      <Figure name="Tokens out">{totals.outputTokens}</Figure>
      <Figure name="Input from the cache">
        {totals.cacheShare === null ? <Missing why="No input yet" /> : `${String(Math.round(totals.cacheShare * 100))} %`}
      </Figure>
      <Figure name="Cost">
        <Money cost={{ usd: totals.costUsd, complete: totals.costComplete }} none="" />
        {budget.data !== undefined && ` of ${usd(budget.data.runBudgetUsd)}`}
      </Figure>
      <Figure name="Model calls">{totals.modelCalls}</Figure>
      <Figure name="Tool calls">
        {totals.toolCalls}
        {totals.deniedCalls > 0 && `, ${String(totals.deniedCalls)} denied`}
      </Figure>
    </dl>
  );
}

function Figure({ name, children }: { name: string; children: React.ReactNode }) {
  return (
    <div>
      <dt>{name}</dt>
      <dd>{children}</dd>
    </div>
  );
}

function Attempt({
  attempt,
  policyOnly,
  selected,
  select,
}: {
  attempt: RunAttempt;
  policyOnly: boolean;
  selected: RunStep | undefined;
  select: (step: RunStep) => void;
}) {
  const name = `Attempt ${String(attempt.attempt)}`;
  return (
    <section aria-label={name}>
      <div className={ui.row}>
        <h3>{name}</h3>
        <Status kind="attempt" value={attempt.outcome} />
      </div>
      <p className={ui.muted}>
        {attempt.startedAt === null ? (
          'Its start was not recorded.'
        ) : (
          <>
            {attempt.startKnown ? 'Started ' : 'Its start was not recorded; counted from its first step, '}
            <Moment at={attempt.startedAt} />
          </>
        )}{' '}
        · {plural(attempt.steps.length, 'step')}
      </p>
      <Steps steps={attempt.steps} policyOnly={policyOnly} selected={selected} select={select} />
    </section>
  );
}

function Steps({
  steps,
  policyOnly,
  selected,
  select,
}: {
  steps: RunStep[];
  policyOnly: boolean;
  selected: RunStep | undefined;
  select: (step: RunStep) => void;
}) {
  return (
    <ul className={styles.steps}>
      {steps
        .filter((step) => !policyOnly || step.kind === 'POLICY')
        .map((step) => (
          <li key={keyOf(step)}>
            <button
              type="button"
              className={styles.step}
              aria-pressed={selected !== undefined && keyOf(selected) === keyOf(step)}
              onClick={() => {
                select(step);
              }}
            >
              <span className={styles.when}>
                {step.offsetMillis === null ? '—' : `+${duration(step.offsetMillis / 1000)}`}
              </span>
              <span className={styles.kind}>{KINDS[step.kind]}</span>
              <span className={styles.name}>
                <Untrusted text={step.name} />
              </span>
              <Status kind="step" value={step.outcome} />
            </button>
          </li>
        ))}
    </ul>
  );
}

function Actions({ trace }: { trace: RunTrace }) {
  const replays = replaysRuns(useSession());
  const navigate = useNavigate();
  const budget = useQuery(queries.runBudget(trace.runId));
  const unfinished = trace.status === 'QUEUED' || trace.status === 'RUNNING';
  const path = `/runs/${encodeURIComponent(trace.runId)}`;
  return (
    <div className={ui.stack}>
      <div className={ui.actions}>
        <DownloadTrace run={trace.runId} />
        {replays && trace.replayUnavailable === null && budget.data !== undefined && (
          <Decide
            decision={{
              name: 'Replay run',
              title: 'Replay this run',
              effect: (
                <>
                  <p>
                    A replay calls the model again and costs money, up to {usd(budget.data.runBudgetUsd)}. This run cost{' '}
                    <Money cost={{ usd: trace.totals.costUsd, complete: trace.totals.costComplete }} none="" />.
                  </p>
                  <p>It starts from the changes and reports of then. Nothing of it reaches the work item.</p>
                </>
              ),
              path: `${path}/replays`,
              body: () => ({}),
              then: (answer) => {
                void navigate(`/runs/${(answer as { runId: string }).runId}`);
              },
            }}
          />
        )}
        {replays && trace.purpose === 'REPLAY' && unfinished && (
          <Decide
            decision={{
              name: 'Stop replay',
              title: 'Stop this replay',
              effect: <p>Its agent gets no further model call and its sandbox is removed. Its trace stays.</p>,
              path: `${path}/stop`,
              body: () => ({}),
              danger: true,
            }}
          />
        )}
      </div>
      {replays && trace.replayUnavailable !== null && !unfinished && trace.purpose !== 'REPLAY' && (
        <p className={ui.muted}>No replay: {trace.replayUnavailable}.</p>
      )}
    </div>
  );
}

function DownloadTrace({ run }: { run: string }) {
  const sending = useRef(false);
  const [pending, setPending] = useState(false);
  const [problem, setProblem] = useState<Error | null>(null);

  async function download() {
    if (sending.current) {
      return;
    }
    sending.current = true;
    setPending(true);
    setProblem(null);
    try {
      const file = await getFile(`/runs/${encodeURIComponent(run)}/trace/export`);
      const link = document.createElement('a');
      link.href = URL.createObjectURL(file);
      link.download = `run-${run}-trace.json`;
      link.click();
      URL.revokeObjectURL(link.href);
    } catch (e) {
      setProblem(e as Error);
    } finally {
      sending.current = false;
      setPending(false);
    }
  }

  return (
    <div className={ui.stack}>
      <button
        type="button"
        className={ui.button}
        disabled={pending}
        aria-describedby="download-recorded"
        onClick={() => void download()}
      >
        Download trace
      </button>
      <span id="download-recorded" className={ui.muted}>
        The download is recorded with your name.
      </span>
      <Problem error={problem} doing="The trace was not downloaded." />
    </div>
  );
}
