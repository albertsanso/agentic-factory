import { useId, useState } from 'react';
import { Link } from 'react-router';
import { iterationsOf, useSend } from '../api/queries';
import type { Iteration, IterationReport, OpenRequirement } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted } from '../components/Untrusted';
import { Money, plural } from '../components/values';
import { hours } from './IterationCapacity';
import styles from './Iterations.module.css';

export function Report({ project, report, status }: { project: string; report: IterationReport; status: string }) {
  const requirement = (number: number, title: string) => (
    <Link to={`/projects/${project}/requirements/${String(number)}`}>
      {number}: <Untrusted text={title} />
    </Link>
  );
  return (
    <Card title={status === 'ACTIVE' ? 'What it has reached so far' : 'Report'}>
      <div className={ui.stack}>
        <dl className={styles.figures}>
          <div>
            <dt>Criteria covered by a test</dt>
            <dd>
              {report.covered} of {report.criteria}
            </dd>
          </div>
          <div>
            <dt>Estimated cost</dt>
            <dd>
              <Money cost={report.estimated} none="Not estimated" />
            </dd>
          </div>
          <div>
            <dt>Actual cost</dt>
            <dd>
              <Money cost={report.actual} none="Not known" />
            </dd>
          </div>
          <div>
            <dt>Cost of the proposals</dt>
            <dd>
              <Money cost={report.planning} none="None" />
            </dd>
          </div>
          <div>
            <dt>Estimated review time</dt>
            <dd>{hours(report.review.estimatedHours)}</dd>
          </div>
          <div>
            <dt>Decisions of people</dt>
            <dd>
              {report.review.decisions}, which waited {hours(report.review.waitedMinutes / 60)} in all
            </dd>
          </div>
        </dl>
        <p className={ui.muted}>How long a decision waited is not how long somebody reviewed. Nobody measures that.</p>
        <div>
          <h3>Delivered</h3>
          {report.delivered.length === 0 ? (
            <p>No requirement yet.</p>
          ) : (
            <ul className={ui.list}>
              {report.delivered.map((one) => (
                <li key={one.requirement}>
                  {requirement(one.requirement, one.title)}, version {one.version}
                </li>
              ))}
            </ul>
          )}
        </div>
        {report.open.length > 0 && (
          <div>
            <h3>Unfinished</h3>
            <ul className={ui.list}>
              {report.open.map((one) => (
                <li key={one.requirement}>
                  {requirement(one.requirement, one.title)}, version {one.version}
                  {one.criteria.length > 0 && `. Open: ${one.criteria.join(', ')}`}
                  {one.decision !== null &&
                    (one.decision === 'return' ? '. Returned to the backlog' : '. Carried over to the next iteration')}
                </li>
              ))}
            </ul>
          </div>
        )}
        {report.work.length > 0 && (
          <div>
            <h3>Work items</h3>
            <ul className={ui.list}>
              {report.work.map((work) => (
                <li key={work.id} className={ui.row}>
                  <span className={ui.chips}>
                    <Link to={`/work-items/${work.id}`}>
                      <Untrusted text={work.title} />
                    </Link>
                    <Status kind="workItem" value={work.status} />
                  </span>
                  <span className={ui.muted}>
                    Requirement {work.requirement}
                    {work.carriedOver && ', carried over: only its cost since the start counts'}
                    {' · '}
                    <Money cost={work.cost} none="No cost yet" />
                  </span>
                </li>
              ))}
            </ul>
          </div>
        )}
        <div>
          <h3>Open findings</h3>
          {report.findings.length === 0 ? (
            <p>None.</p>
          ) : (
            <ul className={ui.list}>
              {report.findings.map((finding, index) => (
                <li key={index}>
                  <span className={ui.chips}>
                    <Status kind="severity" value={finding.severity} />
                    <span className={ui.code}>
                      <Untrusted text={finding.path} />
                    </span>
                  </span>
                  <p>
                    <Untrusted text={finding.problem} />
                  </p>
                  <p className={ui.muted}>
                    {finding.source === null ? 'Found by an agent' : `Found by ${finding.source}`}, in{' '}
                    <Link to={`/work-items/${finding.workItem}`}>its work item</Link>
                  </p>
                </li>
              ))}
            </ul>
          )}
        </div>
        {report.unplanned.length > 0 && (
          <div>
            <h3>Work outside the scope</h3>
            <ul className={ui.list}>
              {report.unplanned.map((work) => (
                <li key={work.id}>
                  <span className={ui.chips}>
                    <Link to={`/work-items/${work.id}`}>
                      <Untrusted text={work.title} />
                    </Link>
                    <Status kind="workItem" value={work.status} />
                  </span>
                  <p className={ui.muted}>
                    Asked for by {work.requester} · <Money cost={work.cost} none="No cost yet" />
                    {work.urgentReason !== null && (
                      <>
                        {' · Urgent: '}
                        <Untrusted text={work.urgentReason} />
                      </>
                    )}
                  </p>
                </li>
              ))}
            </ul>
          </div>
        )}
      </div>
    </Card>
  );
}

/** Closing asks for a decision about each unfinished requirement, and says what each decision ends. */
export function CloseIteration({ project, iteration }: { project: string; iteration: Iteration }) {
  const id = useId();
  const open = iteration.report?.open ?? [];
  const [chosen, setChosen] = useState<Record<number, string>>({});
  const [missing, setMissing] = useState(false);
  const close = useSend<object, Iteration>(
    () => `${iterationsOf(project)}/${String(iteration.number)}/close`,
    (body) => body,
  );
  const undecided = open.filter(({ requirement }) => chosen[requirement] === undefined);
  const ended = open.filter(({ requirement }) => chosen[requirement] === 'return').flatMap(({ live }) => live);
  const closedPulls = ended.filter(({ pullRequestUrl }) => pullRequestUrl !== null).length;
  return (
    <Card title="Close the iteration" waiting>
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          setMissing(undecided.length > 0);
          if (undecided.length > 0) {
            document.getElementById(`${id}-${String(undecided[0]?.requirement)}`)?.focus();
            return;
          }
          close.send({ decisions: open.map(({ requirement }) => ({ requirement, decision: chosen[requirement] })) });
        }}
      >
        {open.length === 0 ? (
          <p>Every requirement of its scope is delivered.</p>
        ) : (
          <p>Of its scope, {plural(open.length, 'requirement is', 'requirements are')} unfinished. Decide about each.</p>
        )}
        {open.map((one) => (
          <fieldset key={one.requirement} className={styles.decision}>
            <legend>
              {one.requirement}: <Untrusted text={one.title} />
            </legend>
            <label className={styles.choice}>
              <input
                id={`${id}-${String(one.requirement)}`}
                type="radio"
                name={`${id}-${String(one.requirement)}`}
                checked={chosen[one.requirement] === 'carry-over'}
                aria-describedby={`${id}-${String(one.requirement)}-carry`}
                onChange={() => {
                  setChosen({ ...chosen, [one.requirement]: 'carry-over' });
                }}
              />
              Carry it over
            </label>
            <span id={`${id}-${String(one.requirement)}-carry`} className={ui.muted}>
              It is in the next plan, which counts only what is open. Its work goes on.
            </span>
            <label className={styles.choice}>
              <input
                type="radio"
                name={`${id}-${String(one.requirement)}`}
                checked={chosen[one.requirement] === 'return'}
                aria-describedby={`${id}-${String(one.requirement)}-return`}
                onChange={() => {
                  setChosen({ ...chosen, [one.requirement]: 'return' });
                }}
              />
              Return it to the backlog
            </label>
            <div id={`${id}-${String(one.requirement)}-return`}>
              <Ends requirement={one} />
            </div>
            {missing && chosen[one.requirement] === undefined && (
              <span className={ui.wrong}>Decide about requirement {one.requirement}.</span>
            )}
          </fieldset>
        ))}
        {ended.length > 0 && (
          <p role="status" className={ui.notice}>
            Closing cancels {plural(ended.length, 'work item')}
            {closedPulls > 0 && ` and closes ${plural(closedPulls, 'pull request')}`}. This cannot be undone.
          </p>
        )}
        <Problem error={close.problem} doing="The iteration was not closed." />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={close.pending}>
            {close.pending ? 'Closing…' : 'Close the iteration'}
          </button>
        </div>
      </form>
    </Card>
  );
}

function Ends({ requirement }: { requirement: OpenRequirement }) {
  return requirement.live.length === 0 ? (
    <span className={ui.muted}>No work of it runs, so nothing is cancelled.</span>
  ) : (
    <>
      <span className={ui.muted}>This cancels:</span>
      <ul className={styles.ends}>
        {requirement.live.map((work) => (
          <li key={work.id}>
            <Link to={`/work-items/${work.id}`}>
              <Untrusted text={work.title} />
            </Link>
            {work.pullRequestUrl !== null && (
              <>
                , and <OutsideLink url={work.pullRequestUrl}>its pull request</OutsideLink> will be closed
              </>
            )}
          </li>
        ))}
      </ul>
    </>
  );
}
