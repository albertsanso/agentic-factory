import { useQuery } from '@tanstack/react-query';
import { queries } from '../api/queries';
import type { Session } from '../api/types';
import { Untrusted } from '../components/Untrusted';
import { Moment } from '../components/values';
import ui from '../components/ui.module.css';
import { Decide } from '../pages/AgentActions';
import { useSession } from './session';

/** Operators and security approvers stop it. The server checks it again. */
function stops(session: Session): boolean {
  return session.role === 'operator' || (session.role === 'requester' && session.approves.includes('security'));
}

/** Only an operator who is also a security approver lifts the stop. */
function lifts(session: Session): boolean {
  return session.role === 'operator' && session.approves.includes('security');
}

/** Whether all automatic merging is stopped, on every page, with the way to stop it and to lift the stop. */
export function AutomaticMerging() {
  const session = useSession();
  const found = useQuery(queries.automaticMerging);
  const state = found.data;
  if (state === undefined) {
    return null;
  }
  if (!state.stopped) {
    return stops(session) ? (
      <div className={ui.actions}>
        <Decide
          decision={{
            name: 'Stop automatic merging',
            title: 'Stop all automatic merging?',
            effect: (
              <p>
                From now on, no project merges without a person. A merge that the platform is carrying out can still
                end. Only an operator who is also a security approver can lift the stop.
              </p>
            ),
            path: '/automatic-merging/stop',
            body: () => ({}),
            danger: true,
          }}
        />
      </div>
    ) : null;
  }
  return (
    <div className={ui.notice} role="status">
      <p>
        <strong>Automatic merging is stopped.</strong> People merge every pull request.
        {state.actor !== null && state.at !== null && (
          <>
            {' '}
            <Untrusted text={state.actor} /> stopped it <Moment at={state.at} />.
          </>
        )}
      </p>
      {lifts(session) ? (
        <Decide
          decision={{
            name: 'Lift the stop',
            title: 'Let the factory merge again?',
            effect: <p>Projects that allow automatic merging merge again from the next look at their pull requests.</p>,
            path: '/automatic-merging/resume',
            body: ({ reason }) => ({ reason }),
            reason: 'required',
          }}
        />
      ) : (
        <p className={ui.muted}>An operator who is also a security approver can lift the stop.</p>
      )}
    </div>
  );
}
