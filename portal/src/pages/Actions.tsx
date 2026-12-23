import { useRef, useState } from 'react';
import { useSend } from '../api/queries';
import type { Budget, Verification, WorkItem } from '../api/types';
import { Card } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { Words } from '../components/Untrusted';
import { latestOfEachStage } from './Results';

/** One for the whole page: a refusal is still shown when the state that it is about has changed. */
export function useAction(workItem: WorkItem) {
  return useSend<{ action: string; answer?: string }, WorkItem>(
    ({ action }) => `/work-items/${workItem.id}/${action}`,
    ({ answer }) => (answer === undefined ? undefined : { answer }),
  );
}

type Action = ReturnType<typeof useAction>;

/** The actions that the state allows and that are not about a block. {@code allowed}: whether the role may act. */
export function Actions({ workItem, allowed, action }: { workItem: WorkItem; allowed: boolean; action: Action }) {
  const [asking, setAsking] = useState(false);
  const can = (name: string) => allowed && workItem.actions.includes(name);
  return (
    <>
      <div className={ui.actions}>
        {can('PAUSE') && (
          <button
            type="button"
            className={ui.button}
            disabled={action.pending}
            onClick={() => {
              action.send({ action: 'pause' });
            }}
          >
            Pause
          </button>
        )}
        {can('RESUME') && (
          <button
            type="button"
            className={ui.primary}
            disabled={action.pending}
            onClick={() => {
              action.send({ action: 'resume' });
            }}
          >
            Resume
          </button>
        )}
        {can('CANCEL') && (
          <button
            type="button"
            className={ui.danger}
            disabled={action.pending}
            onClick={() => {
              action.forget();
              setAsking(true);
            }}
          >
            Cancel the work
          </button>
        )}
      </div>
      {asking && (
        <Dialog
          title="Cancel this work item?"
          onClose={() => {
            setAsking(false);
          }}
        >
          <div className={ui.stack}>
            <p>
              This cannot be undone. Running agents stop, waiting approvals are withdrawn
              {workItem.delivering || workItem.inReview
                ? ', and its pull request is closed and the branch removed, unless people committed to it'
                : ', and no pull request will be opened'}
              . The change made so far can still be downloaded here.
            </p>
            <Problem error={action.problem} />
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.danger}
                disabled={action.pending || !can('CANCEL')}
                onClick={() => {
                  action.send({ action: 'cancel' }, () => {
                    setAsking(false);
                  });
                }}
              >
                Yes, cancel the work
              </button>
              <button
                type="button"
                className={ui.button}
                onClick={() => {
                  setAsking(false);
                }}
              >
                No, keep it
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  );
}

/** Comes first on the page of a blocked work item: why it waits, and what a person can do. */
export function Blocked({
  workItem,
  allowed,
  action,
  budget,
  verifications,
}: {
  workItem: WorkItem;
  allowed: boolean;
  action: Action;
  budget: Budget | undefined;
  verifications: Verification[];
}) {
  const [answer, setAnswer] = useState('');
  const [missing, setMissing] = useState(false);
  const field = useRef<HTMLTextAreaElement>(null);
  const can = (name: string) => allowed && workItem.actions.includes(name);
  const stage = workItem.stage === null ? 'before its first stage' : `at the stage “${workItem.stage}”`;
  return (
    <Card title={`Blocked ${workItem.delivering ? 'while opening the pull request' : stage}`} waiting>
      <div className={ui.stack}>
        <Words text={workItem.blockedReason ?? 'No reason was given.'} />
        <ApiNeeded workItem={workItem} budget={budget} verifications={verifications} />
        {can('ANSWER') && (
          <form
            className={ui.form}
            noValidate
            onSubmit={(event) => {
              event.preventDefault();
              if (answer.trim() === '') {
                setMissing(true);
                field.current?.focus();
                return;
              }
              setMissing(false);
              action.send({ action: 'answer', answer }, () => {
                setAnswer('');
              });
            }}
          >
            <div className={ui.field}>
              <label htmlFor="answer">Your answer</label>
              <textarea
                id="answer"
                ref={field}
                value={answer}
                aria-invalid={missing}
                aria-describedby="answer-missing answer-hint"
                onChange={(event) => {
                  setAnswer(event.target.value);
                }}
              />
              <span id="answer-missing" className={ui.wrong} aria-live="polite">
                {missing && 'Write an answer, or retry without one.'}
              </span>
              <span id="answer-hint" className={ui.hint}>
                The stage runs again, and every later run gets your answer too.
              </span>
            </div>
            <div className={ui.actions}>
              <button type="submit" className={ui.primary} disabled={action.pending}>
                Answer and continue
              </button>
              {can('RETRY') && <Retry label="Retry without an answer" action={action} />}
            </div>
          </form>
        )}
        {!can('ANSWER') && can('RETRY') && (
          <div className={ui.actions}>
            <Retry
              label={workItem.delivering ? 'Try to open the pull request again' : 'Retry'}
              action={action}
            />
          </div>
        )}
      </div>
    </Card>
  );
}

function Retry({ label, action }: { label: string; action: Action }) {
  return (
    <button
      type="button"
      className={ui.button}
      disabled={action.pending}
      onClick={() => {
        action.send({ action: 'retry' });
      }}
    >
      {label}
    </button>
  );
}

/** Two ways on are not part of the portal. Without them a retry would only be blocked again. */
function ApiNeeded({
  workItem,
  budget,
  verifications,
}: {
  workItem: WorkItem;
  budget: Budget | undefined;
  verifications: Verification[];
}) {
  const failed = latestOfEachStage(verifications).filter(
    (verification) => verification.status === 'FAILED' && verification.stage === workItem.stage,
  );
  const open = failed.flatMap((verification) =>
    verification.findings.filter((finding) => finding.acceptedBy === null && finding.fingerprint !== null),
  );
  const spent =
    (budget !== undefined && budget.leftUsd <= 0) || /\bbudget\b.*\bused up\b/i.test(workItem.blockedReason ?? '');
  return (
    <>
      {spent && (
        <p className={ui.notice}>
          The budget is used up. Before a retry, an operator must raise it with the API:{' '}
          <code className={ui.code}>PUT /work-items/{workItem.id}/budget</code>
        </p>
      )}
      {open.length > 0 && (
        <div className={ui.notice}>
          <p>
            Checks of the factory found something. If it is a false positive, a person with the approver role security who
            did not request this work can accept it with the API, before a retry:{' '}
            <code className={ui.code}>POST /work-items/{workItem.id}/accepted-findings</code>
          </p>
          <ul>
            {open.map((finding) => (
              <li key={finding.fingerprint}>
                {finding.check}: fingerprint <code className={ui.code}>{finding.fingerprint}</code>
              </li>
            ))}
          </ul>
        </div>
      )}
    </>
  );
}
