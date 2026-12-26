import { useQuery } from '@tanstack/react-query';
import { useId, useRef, useState } from 'react';
import { agentOf, queries, useSend } from '../api/queries';
import type { AgentCanary, AgentRole, AgentVersion, Evaluation } from '../api/types';
import { Loaded } from '../components/Card';
import { Dialog } from '../components/Dialog';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { plural, usd } from '../components/values';
import styles from './Agents.module.css';
import projects from './Projects.module.css';

const id = encodeURIComponent;

/** What a decision sends. What is null is left out of it, or was not asked for. */
interface Entries {
  reason: string;
  limitUsd: string;
  repositories: string[];
}

interface Decision {
  /** The words of the button that opens it, and its title. */
  name: string;
  title: string;
  /** What it does to new work and to work in progress. */
  effect: React.ReactNode;
  path: string;
  body: (entries: Entries) => unknown;
  reason?: 'required' | 'optional';
  limit?: { label: string; hint: string };
  repositories?: boolean;
  danger?: boolean;
  /** What happens with the answer, once it was accepted. */
  then?: (answer: unknown) => void;
}

const KEEPS = 'Work in progress keeps the version that it has, also through every rework round.';

/** A button that says what it does before it does it. A refusal is shown in its words, with the state loaded again. */
export function Decide({ decision }: { decision: Decision }) {
  const [open, setOpen] = useState(false);
  return (
    <>
      <button
        type="button"
        className={decision.danger === true ? ui.danger : ui.button}
        onClick={() => {
          setOpen(true);
        }}
      >
        {decision.name}
      </button>
      {open && (
        <Deciding
          decision={decision}
          close={() => {
            setOpen(false);
          }}
        />
      )}
    </>
  );
}

function Deciding({ decision, close }: { decision: Decision; close: () => void }) {
  const [entries, setEntries] = useState<Entries>({ reason: '', limitUsd: '', repositories: [] });
  const [missing, setMissing] = useState<keyof Entries | null>(null);
  const form = useRef<HTMLFormElement>(null);
  const field = useId();
  const sending = useSend<unknown, unknown>(
    () => decision.path,
    (body) => body,
    { once: true, ...(decision.then === undefined ? {} : { accepted: decision.then }) },
  );
  const { reason, limit, repositories } = decision;

  function firstMissing(): keyof Entries | null {
    if (repositories === true && entries.repositories.length === 0) {
      return 'repositories';
    }
    if (limit !== undefined && !(Number(entries.limitUsd.trim().replace(',', '.')) > 0)) {
      return 'limitUsd';
    }
    return reason === 'required' && entries.reason.trim() === '' ? 'reason' : null;
  }

  function change(changed: Partial<Entries>) {
    setEntries((current) => ({ ...current, ...changed }));
  }

  return (
    <Dialog title={decision.title} onClose={close}>
      <form
        ref={form}
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          const first = firstMissing();
          setMissing(first);
          if (first !== null) {
            form.current?.querySelector<HTMLElement>(`[name="${first}"]`)?.focus();
            return;
          }
          sending.send(decision.body(entries), close);
        }}
      >
        <div className={ui.stack}>{decision.effect}</div>
        {repositories === true && (
          <Repositories
            chosen={entries.repositories}
            missing={missing === 'repositories'}
            choose={(chosen) => {
              change({ repositories: chosen });
            }}
          />
        )}
        {limit !== undefined && (
          <div className={ui.field}>
            <label htmlFor={`${field}-limit`}>{limit.label}</label>
            <input
              id={`${field}-limit`}
              name="limitUsd"
              inputMode="decimal"
              autoComplete="off"
              value={entries.limitUsd}
              aria-invalid={missing === 'limitUsd'}
              aria-describedby={`${field}-limit-missing ${field}-limit-hint`}
              onChange={(event) => {
                change({ limitUsd: event.target.value });
              }}
            />
            <span id={`${field}-limit-missing`} className={ui.wrong} aria-live="polite">
              {missing === 'limitUsd' && 'Write an amount above 0.'}
            </span>
            <span id={`${field}-limit-hint`} className={ui.hint}>
              {limit.hint}
            </span>
          </div>
        )}
        {reason !== undefined && (
          <div className={ui.field}>
            <label htmlFor={`${field}-reason`}>{reason === 'required' ? 'Reason' : 'Reason, if you want to give one'}</label>
            <textarea
              id={`${field}-reason`}
              name="reason"
              value={entries.reason}
              aria-invalid={missing === 'reason'}
              aria-describedby={`${field}-reason-missing`}
              onChange={(event) => {
                change({ reason: event.target.value });
              }}
            />
            <span id={`${field}-reason-missing`} className={ui.wrong} aria-live="polite">
              {missing === 'reason' && 'Write a reason. It is recorded with your name.'}
            </span>
          </div>
        )}
        <Problem error={sending.problem} doing="This was not done." />
        <div className={ui.actions}>
          <button
            type="submit"
            className={decision.danger === true ? ui.danger : ui.primary}
            disabled={sending.pending}
          >
            {decision.name}
          </button>
          <button type="button" className={ui.button} onClick={close}>
            {sending.problem === null ? 'Not now' : 'Close'}
          </button>
        </div>
      </form>
    </Dialog>
  );
}

function Repositories({
  chosen,
  missing,
  choose,
}: {
  chosen: string[];
  missing: boolean;
  choose: (chosen: string[]) => void;
}) {
  const found = useQuery(queries.repositories);
  const wrong = useId();
  return (
    <fieldset className={projects.group} aria-describedby={wrong}>
      <legend>Repositories whose new work it gets</legend>
      <Loaded query={found}>
        {(names) =>
          names.map((name) => (
            <label key={name} className={projects.choice}>
              <input
                type="checkbox"
                name="repositories"
                checked={chosen.includes(name)}
                onChange={(event) => {
                  choose(event.target.checked ? [...chosen, name] : chosen.filter((other) => other !== name));
                }}
              />
              {name}
            </label>
          ))
        }
      </Loaded>
      <span id={wrong} className={ui.wrong} aria-live="polite">
        {missing && 'Choose at least one repository.'}
      </span>
    </fieldset>
  );
}

function amount(text: string): number {
  return Number(text.trim().replace(',', '.'));
}

function reasonOf({ reason }: Entries): string | null {
  return reason.trim() === '' ? null : reason;
}

/** The buttons of a version, and in words why another is not there. */
export function VersionActions({
  role,
  version,
  evaluations,
  releasedBefore,
}: {
  role: AgentRole;
  version: AgentVersion;
  evaluations: Evaluation[];
  releasedBefore: boolean;
}) {
  const { actions, settings } = version;
  if (actions === null) {
    return null;
  }
  const number = settings.version;
  const running = evaluations.find((one) => one.version === number && one.status === 'RUNNING');
  const untested = !role.hasSuite && (
    <p className={ui.notice}>
      <strong>Nothing tested this version.</strong> The role {role.role} has no suite.
    </p>
  );
  const refused = [
    ['Evaluate', actions.evaluate],
    ['Canary', actions.canary],
    ['Release', actions.release],
  ] as const;
  return (
    <>
      <div className={ui.actions}>
        {running !== undefined ? (
          <Progress evaluation={running} />
        ) : (
          actions.evaluate.possible && (
            <Decide
              decision={{
                name: 'Evaluate',
                title: `Evaluate ${role.role} ${number}?`,
                effect: (
                  <p>
                    Runs every task of the suites of the role, and those of the released version if it has no result on
                    them. No work item is involved, and new work gets the same versions as before.
                  </p>
                ),
                path: '/evaluations',
                body: ({ limitUsd }) => ({ role: role.role, version: number, limitUsd: amount(limitUsd) }),
                limit: {
                  label: 'Limit in US dollars',
                  hint: 'Each evaluation that this starts may cost as much. It stops when it is used up.',
                },
              }}
            />
          )
        )}
        {actions.canary.possible && (
          <Decide
            decision={{
              name: 'Start a canary',
              title: `Try ${role.role} ${number} on part of the work?`,
              effect: (
                <>
                  <p>
                    New work of the repositories that you choose gets it, and all other new work the released version. {KEEPS}
                  </p>
                  {untested}
                </>
              ),
              path: `${agentOf(role.role)}/canaries`,
              body: (entries) => ({
                version: number,
                repositories: entries.repositories,
                limitUsd: amount(entries.limitUsd),
                reason: reasonOf(entries),
              }),
              repositories: true,
              limit: {
                label: 'Limit per work item in US dollars',
                hint: 'It falls back when its runs cost more than this per work item, on average.',
              },
              reason: actions.canary.needsReason ? 'required' : 'optional',
            }}
          />
        )}
        {actions.release.possible && (
          <Decide
            decision={{
              name: releasedBefore ? 'Go back to it' : 'Release',
              title: releasedBefore ? `Go back to ${role.role} ${number}?` : `Release ${role.role} ${number}?`,
              effect: (
                <>
                  <p>
                    All new work gets it{role.released !== null && ` in place of ${role.released}`}
                    {role.canary !== null &&
                      (role.canary === number
                        ? ', and its canary ends'
                        : `, except that of the canary of ${role.canary}, which goes on`)}
                    . {KEEPS}
                  </p>
                  {releasedBefore && <p>It was released before, so it needs no evaluation and no reason.</p>}
                  {actions.release.needsReason && untested}
                </>
              ),
              path: `${agentOf(role.role)}/releases`,
              body: (entries) => ({ version: number, reason: reasonOf(entries) }),
              reason: actions.release.needsReason ? 'required' : 'optional',
            }}
          />
        )}
      </div>
      {refused.some(([, action]) => !action.possible) && (
        <ul className={styles.impossible} aria-label={`What is not possible with ${number}`}>
          {refused
            .filter(([, action]) => !action.possible)
            .map(([name, action]) => (
              <li key={name}>
                {name}: {action.refusal}
              </li>
            ))}
        </ul>
      )}
    </>
  );
}

/** Of an evaluation that runs, with the button that stops it only where {@code stop} says so. */
export function Progress({ evaluation, stop = false }: { evaluation: Evaluation; stop?: boolean }) {
  const settled = evaluation.suites.reduce((sum, suite) => sum + suite.passed + suite.failed + suite.notGraded, 0);
  const all = evaluation.suites.reduce((sum, suite) => sum + suite.open, settled);
  return (
    <>
      <span role="status">
        Being evaluated: {settled} of {plural(all, 'run')} done, {usd(evaluation.costUsd)} of{' '}
        {usd(evaluation.limitUsd)} spent
      </span>
      {stop && (
        <Decide
          decision={{
            name: 'Stop the evaluation',
            title: `Stop the evaluation of ${evaluation.version}?`,
            effect: (
              <p>
                Its runs are cancelled. What was graded stays, and evaluating the version again goes on from there. It
                changes nothing for new work or for work in progress.
              </p>
            ),
            path: `/evaluations/${id(evaluation.id)}/stop`,
            body: () => undefined,
            danger: true,
          }}
        />
      )}
    </>
  );
}

export function Withdraw({ role, released, canary }: { role: string; released: string | null; canary: AgentCanary }) {
  return (
    <Decide
      decision={{
        name: 'Withdraw the canary',
        title: `Withdraw the canary of ${role} ${canary.version}?`,
        effect: (
          <p>
            New work of {canary.repositories.join(', ')} gets the released version{released !== null && ` ${released}`} again. {KEEPS}
          </p>
        ),
        path: `${agentOf(role)}/canaries/${id(canary.id)}/withdraw`,
        body: ({ reason }) => ({ reason }),
        reason: 'required',
        danger: true,
      }}
    />
  );
}

/** For a version that has tools that are new to its role. */
export function Approval({ role, version }: { role: string; version: AgentVersion }) {
  const { actions, settings } = version;
  if (actions?.approve == null || actions.decline === null) {
    return null;
  }
  const path = `${agentOf(role)}/versions/${id(settings.version)}`;
  return (
    <div className={ui.stack}>
      {actions.approve.refusal !== null && <p className={ui.notice}>{actions.approve.refusal}</p>}
      <div className={ui.actions}>
        {actions.approve.possible && (
          <Decide
            decision={{
              name: 'Approve the tools',
              title: `Approve ${role} ${settings.version}?`,
              effect: (
                <p>
                  It can then be evaluated, tried and released, as can later versions with the same tools. No work gets it by
                  this alone, and nothing changes for work in progress. This cannot be undone.
                </p>
              ),
              path: `${path}/approve`,
              body: () => undefined,
            }}
          />
        )}
        {actions.decline.possible && (
          <Decide
            decision={{
              name: 'Decline it',
              title: `Decline ${role} ${settings.version}?`,
              effect: <p>No run ever gets it. This cannot be undone. New work and work in progress are not affected.</p>,
              path: `${path}/decline`,
              body: ({ reason }) => ({ reason }),
              reason: 'required',
              danger: true,
            }}
          />
        )}
      </div>
    </div>
  );
}
