import { useQuery } from '@tanstack/react-query';
import { useRef, useState } from 'react';
import { useNavigate } from 'react-router';
import { queries, useSend } from '../api/queries';
import type { WorkItem } from '../api/types';
import { Problem } from '../components/Problem';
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

  if (!mayAct(session)) {
    return (
      <>
        <PageHeader title="New intent" />
        <p className={ui.notice}>As {session.role} you can read everything, but not submit work.</p>
      </>
    );
  }

  function submit() {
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
          submit();
        }}
      >
        <Problem error={repositories.error} doing="The repositories cannot be listed." />
        <div className={ui.field}>
          <label htmlFor="intent-repository">Repository</label>
          <select
            id="intent-repository"
            ref={repositoryField}
            value={repository}
            aria-invalid={missing === 'repository'}
            aria-describedby="repository-missing"
            onChange={(event) => {
              setRepository(event.target.value);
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
            aria-invalid={missing === 'text'}
            aria-describedby="text-missing text-hint"
            onChange={(event) => {
              setText(event.target.value);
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
        <Problem error={submission.problem} doing="The intent was not submitted." />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={submission.pending}>
            {submission.pending ? 'Submitting…' : 'Submit'}
          </button>
          <span className={ui.muted}>Work starts at once, under your name. If its workflow begins with a specification, you approve that before any
            code is written.</span>
        </div>
      </form>
    </>
  );
}
