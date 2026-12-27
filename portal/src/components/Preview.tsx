import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { queries, useSend } from '../api/queries';
import type { Preview, PreviewVisit } from '../api/types';
import { mayAct, useSession } from '../shell/session';
import { Card, Loaded } from './Card';
import { Problem } from './Problem';
import ui from './ui.module.css';
import { Untrusted, Words } from './Untrusted';
import { Moment } from './values';

/**
 * The running instance of a change. The server says whether one can be started; the page only offers what it says. It is
 * not shown at all where there is nothing to start and never was one.
 */
export function PreviewPanel({ workItemId }: { workItemId: string }) {
  const preview = useQuery(queries.preview(workItemId));
  // Not before the factory answered, or the card would come and go where there is nothing to preview.
  const nothing = preview.data !== undefined && !preview.data.startable && preview.data.state === null;
  if (nothing || (preview.data === undefined && preview.error === null)) {
    return null;
  }
  return (
    <Card title="Preview">
      <Loaded query={preview}>{(data) => <Panel workItemId={workItemId} preview={data} />}</Loaded>
    </Card>
  );
}

const WORDS: Record<string, string> = {
  STARTING: 'Starting. This can take some minutes.',
  RUNNING: 'Running.',
  FAILED: 'It failed.',
  ENDING: 'Ending.',
  ENDED: 'Ended.',
};

function Panel({ workItemId, preview }: { workItemId: string; preview: Preview }) {
  const allowed = mayAct(useSession());
  const path = () => `/work-items/${encodeURIComponent(workItemId)}/preview`;
  const start = useSend<null, Preview>(path, () => undefined);
  const stop = useSend<null, undefined>(path, () => undefined, { method: 'DELETE' });
  const visit = useSend<null, PreviewVisit>(
    () => `${path()}/visits`,
    () => undefined,
  );
  const [blocked, setBlocked] = useState(false);
  const live = preview.state === 'STARTING' || preview.state === 'RUNNING';

  function open() {
    // Opened at the click, or the browser would take the later navigation for a pop-up.
    const tab = window.open('', '_blank');
    setBlocked(tab === null);
    if (tab === null) {
      return;
    }
    tab.opener = null;
    visit.send(null, ({ url }) => {
      tab.location.assign(url);
    });
  }

  return (
    <div className={ui.stack}>
      <p>
        {preview.state === null ? 'Nothing runs yet.' : (WORDS[preview.state] ?? preview.state)}
        {preview.version !== null && <> Version: {preview.version}.</>}
        {preview.next !== null && <> {preview.next} is starting and takes its place once ready.</>}
      </p>
      {preview.startedBy !== null && preview.startedAt !== null && (
        <p className={ui.muted}>
          Started by {preview.startedBy}, <Moment at={preview.startedAt} />
          {live && preview.endsAt !== null && (
            <>
              . Ends <Moment at={preview.endsAt} />
            </>
          )}
        </p>
      )}
      {preview.reason !== null && !live && (
        <p>
          <Untrusted text={preview.reason} />
        </p>
      )}
      {preview.state === 'FAILED' && preview.output !== null && (
        <details>
          <summary>What the application printed</summary>
          <Words text={preview.output} />
        </details>
      )}
      {(preview.state === 'RUNNING' || preview.startable) && (
        <p className={ui.muted}>Agents wrote this application. Do not type a real password into it.</p>
      )}
      <div className={ui.chips}>
        {preview.state === 'RUNNING' && (
          <button type="button" onClick={open} disabled={visit.pending}>
            Open the preview
          </button>
        )}
        {allowed && preview.startable && !live && (
          <button
            type="button"
            onClick={() => {
              start.send(null);
            }}
            disabled={start.pending}
          >
            Start a preview
          </button>
        )}
        {allowed && live && (
          <button
            type="button"
            onClick={() => {
              stop.send(null);
            }}
            disabled={stop.pending}
          >
            Stop the preview
          </button>
        )}
      </div>
      {blocked && <p>The browser did not open a new tab. Allow pop-ups for the factory and try again.</p>}
      <Problem error={start.problem ?? stop.problem ?? visit.problem} />
    </div>
  );
}
