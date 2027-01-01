import { useQuery } from '@tanstack/react-query';
import { useMemo, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { MergeSample as Sample } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Findings } from '../components/findings';
import { Problem } from '../components/Problem';
import { SpecificationText } from '../components/specification';
import { Missing, Status } from '../components/Status';
import { firstLine, reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment } from '../components/values';
import { Changes, DownloadChange, readChange } from '../diff/Changes';
import { PageHeader } from '../shell/Page';
import { latestOfEachStage } from './Results';

/** The review of a change that the factory merged by itself. It is merged already: a decision reverts nothing. */
export function MergeSample() {
  const id = useParams().id ?? '';
  const sample = useQuery(queries.mergeSample(id));
  if (sample.data != null) {
    return <Details key={id} sample={sample.data} />;
  }
  const unknown = sample.data === null || (sample.error instanceof ApiProblem && sample.error.status === 404);
  return (
    <>
      <PageHeader title={unknown ? 'There is no merge to review' : 'Review of a merged change'} />
      {unknown ? (
        <p>
          Go to the <Link to="/">dashboard</Link>.
        </p>
      ) : sample.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={sample.error} />
      )}
    </>
  );
}

function Details({ sample }: { sample: Sample }) {
  const id = sample.workItemId;
  const workItem = useQuery(queries.workItem(id));
  const specifications = useQuery(queries.specifications(id));
  const verifications = useQuery(queries.verifications(id));
  const change = useQuery(queries.change(id, sample.mergeCommit));
  const read = useMemo(() => (change.data === undefined ? null : readChange(change.data)), [change.data]);
  const title = workItem.data === undefined ? 'Merged change' : firstLine(workItem.data.description);
  return (
    <>
      <PageHeader
        title={reveal(title)}
        name={<Untrusted text={title} />}
        above={<Link to={`/work-items/${id}`}>Work item</Link>}
        below={
          <span className={ui.muted}>
            merged <Moment at={sample.mergedAt} /> as <span className={ui.code}>{sample.mergeCommit}</span>
          </span>
        }
      />
      <p className={ui.notice}>
        This change is merged already. Your decision records what you found and reverts nothing. If it needs a fix,
        submit an intent.
      </p>
      {workItem.data !== undefined && (
        <Card title="What was asked for">
          <Words text={workItem.data.description} />
          <p className={ui.muted}>By {workItem.data.requester}</p>
        </Card>
      )}
      <Card title="Specification">
        <Loaded query={specifications}>
          {(found) => {
            const latest = found.at(-1);
            return latest === undefined ? (
              <Missing why="This work has none." />
            ) : (
              <SpecificationText
                specification={latest}
                criteria={
                  <ul>
                    {latest.criteria.map((criterion) => (
                      <li key={criterion.id}>
                        {criterion.id} <Untrusted text={criterion.text} />
                      </li>
                    ))}
                  </ul>
                }
              />
            );
          }}
        </Loaded>
      </Card>
      <Card title="Change">
        <div className={ui.stack}>
          <DownloadChange workItemId={id} />
          {change.data === undefined && change.error !== null && <Problem error={change.error} />}
          {change.data === undefined && change.error === null && <p role="status">Loading the change…</p>}
          {read?.problem != null && (
            <p role="alert" className={ui.problem}>
              The change cannot be shown. {read.problem} Download it to read it.
            </p>
          )}
          {read?.files != null && <Changes files={read.files} />}
        </div>
      </Card>
      <Card title="Checks and findings">
        <Loaded query={verifications}>
          {(checked) => {
            const latest = latestOfEachStage(checked);
            const findings = latest.flatMap((verification) =>
              verification.findings.map((finding) => ({
                ...finding,
                about: `${finding.check}, found by the checks of the factory`,
              })),
            );
            return (
              <>
                <ul>
                  {latest.map((verification) => (
                    <li key={verification.stage}>
                      {verification.stage} <Status kind="verification" value={verification.status} />
                    </li>
                  ))}
                </ul>
                {findings.length === 0 ? <Missing why="No findings." /> : <Findings findings={findings} />}
              </>
            );
          }}
        </Loaded>
      </Card>
      <Review sample={sample} />
    </>
  );
}

function Review({ sample }: { sample: Sample }) {
  const [description, setDescription] = useState('');
  const [missing, setMissing] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const decision = useSend<{ defect: boolean; description?: string }, Sample>(
    () => `/work-items/${sample.workItemId}/merge-sample`,
    (input) => ({ mergeCommit: sample.mergeCommit, ...input }),
    { once: true },
  );
  if (sample.state !== 'WAITING') {
    return (
      <Card title="Decision">
        {sample.state === 'NOT_DRAWN' ? (
          <p>This merge was not drawn for review.</p>
        ) : (
          <p>
            {sample.state === 'PASSED' ? 'No defect' : 'A defect'}, found by{' '}
            <Untrusted text={sample.decidedBy ?? 'somebody'} />
            {sample.decidedAt !== null && (
              <>
                {' '}
                at <Moment at={sample.decidedAt} />
              </>
            )}
            .
          </p>
        )}
        {sample.description !== null && <Words text={sample.description} />}
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </Card>
    );
  }
  if (!sample.decidable) {
    return (
      <Card title="Your decision">
        <p className={ui.notice}>{sample.reason ?? 'You cannot decide this'}.</p>
      </Card>
    );
  }
  return (
    <Card title="Your decision" waiting>
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
        }}
      >
        <div className={ui.field}>
          <label htmlFor="defect">The defect, if there is one</label>
          <textarea
            id="defect"
            ref={field}
            value={description}
            maxLength={4000}
            aria-invalid={missing}
            aria-describedby="defect-missing"
            onChange={(event) => {
              setDescription(event.target.value);
            }}
          />
          <span id="defect-missing" className={ui.wrong} aria-live="polite">
            {missing && 'Describe the defect.'}
          </span>
        </div>
        <p id="effect" className={ui.muted}>
          Your decision is final. A defect counts against the version of the agent that wrote the change.
        </p>
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.primary}
            aria-describedby="effect"
            disabled={decision.pending}
            onClick={() => {
              setMissing(false);
              decision.send({ defect: false });
            }}
          >
            No defect
          </button>
          <button
            type="button"
            className={ui.danger}
            aria-describedby="effect"
            disabled={decision.pending}
            onClick={() => {
              if (description.trim() === '') {
                setMissing(true);
                field.current?.focus();
                return;
              }
              setMissing(false);
              decision.send({ defect: true, description });
            }}
          >
            There is a defect
          </button>
        </div>
        <Problem error={decision.problem} doing="Your decision was not accepted." />
      </form>
    </Card>
  );
}
