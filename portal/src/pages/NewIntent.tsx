import { useQuery } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import { similarWork } from '../api/client';
import { queries, useSend } from '../api/queries';
import type { SimilarWork, WorkItem } from '../api/types';
import { Problem } from '../components/Problem';
import { Status } from '../components/Status';
import { Untrusted } from '../components/Untrusted';
import { Moment } from '../components/values';
import ui from '../components/ui.module.css';
import { PageHeader } from '../shell/Page';
import { mayAct, useSession } from '../shell/session';

export function NewIntent() {
  const session = useSession();
  const repositories = useQuery(queries.repositories);
  const navigate = useNavigate();
  const [repository, setRepository] = useState('');
  const [text, setText] = useState('');
  const [urgentReason, setUrgentReason] = useState('');
  const [missing, setMissing] = useState<'repository' | 'text' | 'reason' | null>(null);
  const reasonField = useRef<HTMLTextAreaElement>(null);
  const project = useQuery(queries.projects).data?.projects.find(({ repositories: own }) => own.includes(repository));
  const template = useQuery({ ...queries.templates(''), enabled: project?.iterations.mode === 'timeboxed' }).data?.templates
    .find(({ workflow }) => workflow === project?.workflow);
  /** The factory refuses it all the same: this only asks for it before. */
  const needsReason = project?.iterations.mode === 'timeboxed' && template?.iterations.required === true;
  const repositoryField = useRef<HTMLSelectElement>(null);
  const textField = useRef<HTMLTextAreaElement>(null);
  const submission = useSend<{ repository: string; text: string; urgentReason?: string }, WorkItem>(
    () => '/intents',
    (intent) => intent,
  );
  const [checking, setChecking] = useState(false);
  /** What was found for the repository and the text as they are now. */
  const [similar, setSimilar] = useState<SimilarWork[]>([]);
  /** The check that runs, if the page still waits for it. */
  const check = useRef<object | null>(null);
  useEffect(
    () => () => {
      check.current = null;
    },
    [],
  );

  if (!mayAct(session)) {
    return (
      <>
        <PageHeader title="New intent" />
        <p className={ui.notice}>As {session.role} you can read everything, but not submit work.</p>
      </>
    );
  }

  async function submit(anyway: boolean) {
    if (check.current !== null) {
      return;
    }
    if (repository === '') {
      setMissing('repository');
      repositoryField.current?.focus();
    } else if (text.trim() === '') {
      setMissing('text');
      textField.current?.focus();
    } else if (needsReason && urgentReason.trim() === '') {
      setMissing('reason');
      reasonField.current?.focus();
    } else {
      setMissing(null);
      if (!anyway) {
        const own = {};
        check.current = own;
        setChecking(true);
        const found = await similarWork({ repository, text });
        // Whoever left the page meanwhile could not see what was found.
        if (check.current !== own) {
          return;
        }
        check.current = null;
        setChecking(false);
        setSimilar(found);
        if (found.length > 0) {
          return;
        }
      }
      submission.send({ repository, text, ...(urgentReason.trim() === '' ? {} : { urgentReason }) }, (workItem) => {
        void navigate(`/work-items/${workItem.id}`);
      });
    }
  }

  return (
    <>
      <PageHeader title="New intent" />
      <form
        className={`${ui.card ?? ''} ${ui.form ?? ''}`}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          // While matches are shown, only their own button goes on.
          if (similar.length === 0) {
            void submit(false);
          }
        }}
      >
        <Problem error={repositories.error} doing="The repositories cannot be listed." />
        <div className={ui.field}>
          <label htmlFor="intent-repository">Repository</label>
          <select
            id="intent-repository"
            ref={repositoryField}
            value={repository}
            disabled={checking}
            aria-invalid={missing === 'repository'}
            aria-describedby="repository-missing"
            onChange={(event) => {
              setRepository(event.target.value);
              setSimilar([]);
            }}
          >
            <option value="">Choose one</option>
            {repositories.data?.map((name) => (
              <option key={name}>{name}</option>
            ))}
          </select>
          <span id="repository-missing" className={ui.wrong} aria-live="polite">
            {missing === 'repository' && 'Choose the repository to change.'}
          </span>
        </div>
        <div className={ui.field}>
          <label htmlFor="intent-text">What should change?</label>
          <textarea
            id="intent-text"
            ref={textField}
            value={text}
            rows={8}
            readOnly={checking}
            aria-invalid={missing === 'text'}
            aria-describedby="text-missing text-hint"
            onChange={(event) => {
              setText(event.target.value);
              setSimilar([]);
            }}
          />
          <span id="text-missing" className={ui.wrong} aria-live="polite">
            {missing === 'text' && 'Describe the work.'}
          </span>
          <span id="text-hint" className={ui.hint}>
            The first line becomes the title. The agents get the whole text, so keep secrets out of it.
          </span>
        </div>
        {(project?.iterations.mode === 'timeboxed' || submission.problem?.message.startsWith('urgentReason') === true) && (
          <div className={ui.field}>
            <label htmlFor="intent-reason">Why can it not wait for the next iteration?</label>
            <textarea
              id="intent-reason"
              ref={reasonField}
              value={urgentReason}
              rows={2}
              readOnly={checking}
              aria-invalid={missing === 'reason'}
              aria-describedby="reason-missing reason-hint"
              onChange={(event) => {
                setUrgentReason(event.target.value);
              }}
            />
            <span id="reason-missing" className={ui.wrong} aria-live="polite">
              {missing === 'reason' && 'This project needs a reason.'}
            </span>
            <span id="reason-hint" className={ui.hint}>
              {needsReason ? '' : 'Optional. '}It is shown with the work item and in the report of the iteration. The work
              passes every stage, check and approval all the same.
            </span>
          </div>
        )}
        {similar.length > 0 && <SimilarWorkItems works={similar} />}
        <Problem error={submission.problem} doing="The intent was not submitted." />
        <div className={ui.actions}>
          {similar.length === 0 ? (
            <button key="submit" type="submit" className={ui.primary} disabled={checking || submission.pending}>
              {checking ? 'Looking for similar work…' : submission.pending ? 'Submitting…' : 'Submit'}
            </button>
          ) : (
            <button
              key="anyway"
              type="button"
              className={ui.button}
              disabled={submission.pending}
              onClick={() => {
                void submit(true);
              }}
            >
              {submission.pending ? 'Submitting…' : 'Submit anyway'}
            </button>
          )}
          <span className={ui.muted}>Work starts at once, under your name. If its workflow begins with a specification, you approve that before any
            code is written.</span>
        </div>
      </form>
    </>
  );
}

/** Above the button that goes on, so that the second click of a double click does not meet it. */
function SimilarWorkItems({ works }: { works: SimilarWork[] }) {
  const heading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    heading.current?.focus();
  }, []);
  return (
    <section className={ui.notice} aria-labelledby="similar-work">
      <h2 id="similar-work" ref={heading} tabIndex={-1}>
        Somebody may have asked for this already
      </h2>
      <p>
        Nothing is submitted yet. This open work has much the same words. If it does what you want, you need no new one.
        The links open in a new tab, so your text stays here.
      </p>
      <ul className={ui.list}>
        {works.map((work) => (
          <li key={work.id}>
            <div className={ui.row}>
              <Link to={`/work-items/${work.id}`} target="_blank" rel="noopener">
                <Untrusted text={work.title} />
              </Link>
              <Status kind="workItem" value={work.status} />
            </div>
            <div className={ui.muted}>
              {work.stage ?? 'No stage yet'} · {work.requester} · <Moment at={work.receivedAt} />
            </div>
          </li>
        ))}
      </ul>
    </section>
  );
}
