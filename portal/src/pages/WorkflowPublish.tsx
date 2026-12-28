import { useState } from 'react';
import { useNavigate } from 'react-router';
import { useSend } from '../api/queries';
import type { DraftCheck, Published } from '../api/types';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { useSession } from '../shell/session';
import { Changes, Lines, workflowAt } from './workflowWords';

export function Publish({
  name,
  revision,
  check,
  onClose,
  onPublished,
}: {
  name: string;
  revision: number;
  check: DraftCheck;
  onClose: () => void;
  onPublished: () => void;
}) {
  const session = useSession();
  const navigate = useNavigate();
  const [reason, setReason] = useState('');
  const publishing = useSend<object, Published>(
    () => `/workflow-drafts/${encodeURIComponent(name)}/publish`,
    (body) => body,
    { once: true },
  );
  const less = check.lessControl.length > 0;
  const lacksSecurity = less && !session.approves.includes('security');
  return (
    <Dialog title={`Publish ${check.version}?`} onClose={onClose}>
      <form
        className={ui.form}
        onSubmit={(event) => {
          event.preventDefault();
          publishing.send({ revision, reason }, (published) => {
            onPublished();
            void navigate(workflowAt(published.version));
          });
        }}
      >
        <Changes changes={check.changes} />
        {less && (
          <>
            <p>
              <strong>It has less control</strong> than the version it is based on, so publishing it needs an operator who
              also has the approver role security.
              {lacksSecurity && ' You do not have it.'}
            </p>
            <Lines lines={check.lessControl} />
          </>
        )}
        {check.projects.length === 0 ? (
          <p>No project moves to it. No other project, and not the default one, changes.</p>
        ) : (
          <ul>
            {check.projects.map((project) => (
              <li key={project.key}>
                {project.name ?? project.key}:{' '}
                {project.waits
                  ? 'once its iteration is closed. The approval of a scope submitted for the next one no longer holds.'
                  : 'at once'}
              </li>
            ))}
          </ul>
        )}
        <p>Work that is running keeps the version that it started with.</p>
        <label className={ui.field}>
          Why
          <textarea
            value={reason}
            required
            onChange={(event) => {
              setReason(event.target.value);
            }}
          />
        </label>
        <Problem error={publishing.problem} doing="It was not published." />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={publishing.pending || lacksSecurity}>
            {publishing.pending ? 'Publishing…' : 'Publish'}
          </button>
          <button type="button" className={ui.button} onClick={onClose}>
            Cancel
          </button>
        </div>
      </form>
    </Dialog>
  );
}
