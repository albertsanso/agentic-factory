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
  const [missing, setMissing] = useState<'repository' | 'text' | null>(null);
  const repositoryField = useRef<HTMLSelectElement>(null);
  const textField = useRef<HTMLTextAreaElement>(null);
  const submission = useSend<{ repository: string; text: string }, WorkItem>(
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
    } else {
      setMissing(null);
      submission.send({ repository, text }, (workItem) => {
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
