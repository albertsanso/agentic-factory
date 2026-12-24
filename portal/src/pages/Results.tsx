import type { Report, Review, Stage, Verification } from '../api/types';
import { Findings } from '../components/findings';
import { Chip, Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { Moment, plural } from '../components/values';

/**
 * Work that returned has results of stages that it has not reached again: they are about an earlier change. A report of
 * a task has the name of its stage, a slash and the ID of the task.
 */
export function isOutdated(stages: Stage[], stage: string): boolean {
  const [ofTask] = stage.split('/');
  return stages.some((other) => other.stage === ofTask && other.state === 'UPCOMING');
}

function Earlier() {
  return <Missing why="From an earlier round: this stage comes again." />;
}

export function Reports({ reports, stages }: { reports: Report[]; stages: Stage[] }) {
  if (reports.length === 0) {
    return <Missing why="No agent has reported anything yet." />;
  }
  return (
    <ul className={ui.list}>
      {reports.map((report) => (
        <li key={`${report.stage} ${report.role}`} className={ui.stack}>
          <h3>{report.stage}</h3>
          {isOutdated(stages, report.stage) && <Earlier />}
          <Words text={report.text} agent={report.role} />
          {report.findings.length > 0 && (
            <Findings findings={report.findings.map((finding) => ({ ...finding, about: finding.category }))} />
          )}
        </li>
      ))}
    </ul>
  );
}

/** The latest verification of each stage: a later round replaces what an earlier one found. */
export function latestOfEachStage(verifications: Verification[]): Verification[] {
  const latest = new Map<string, Verification>();
  for (const verification of verifications) {
    // Oldest first, so the last one stays, in the place where the stage was first verified.
    latest.set(verification.stage, verification);
  }
  return [...latest.values()];
}

/** A stage that is done and that nobody verified had nothing to meet, which is not the same as passing. */
export function Verifications({ verifications, stages }: { verifications: Verification[]; stages: Stage[] }) {
  const done = stages.filter((stage) => stage.state === 'DONE').map((stage) => stage.stage);
  const latest = latestOfEachStage(verifications);
  const unchecked = done.filter((stage) => !latest.some((verification) => verification.stage === stage));
  if (latest.length === 0 && unchecked.length === 0) {
    return <Missing why="Nothing was checked yet." />;
  }
  return (
    <ul className={ui.list}>
      {latest.map((verification) => (
        <li key={verification.id} className={ui.stack}>
          <div className={ui.row}>
            <h3>{verification.stage}</h3>
            <Status kind="verification" value={verification.status} />
          </div>
          {isOutdated(stages, verification.stage) && <Earlier />}
          {verification.reason !== null && (
            <div>
              <Untrusted text={verification.reason} />
            </div>
          )}
          {verification.criteria.map((criterion) => (
            <div key={criterion.name} className={ui.row}>
              <span>
                {criterion.name} <span className={ui.muted}>required: {criterion.required}</span>
              </span>
              <span className={ui.chips}>
                <span className={ui.muted}>
                  <Untrusted text={criterion.measured ?? 'not measured'} />
                </span>
                {criterion.met ? <Chip tone="green">Met</Chip> : <Chip tone="red">Not met</Chip>}
              </span>
            </div>
          ))}
          {verification.findings.length > 0 && (
            <Findings
              findings={verification.findings.map((finding) => ({
                ...finding,
                about: finding.rule === null ? finding.check : `${finding.check}, ${finding.rule}`,
                more:
                  finding.acceptedBy === null ? null : (
                    <div>
                      <Chip>Accepted by {finding.acceptedBy}</Chip> <Untrusted text={finding.acceptanceReason ?? ''} />
                    </div>
                  ),
              }))}
            />
          )}
          <div className={ui.muted}>
            {verification.finishedAt === null ? (
              'Not finished'
            ) : (
              <>
                Finished <Moment at={verification.finishedAt} />
              </>
            )}
            {verification.vulnerabilityData !== null && ` · vulnerability data of ${verification.vulnerabilityData}`}
          </div>
        </li>
      ))}
      {unchecked.map((stage) => (
        <li key={stage} className={ui.row}>
          <h3>{stage}</h3>
          <Missing why="Nothing was checked: this stage has no exit criteria." />
        </li>
      ))}
    </ul>
  );
}

export function ReviewFindings({ review }: { review: Review }) {
  return review.findings.length === 0 ? (
    <Missing why={review.status === 'POSTED' ? 'The review found nothing.' : 'No findings so far.'} />
  ) : (
    <div className={ui.stack}>
      <p className={ui.muted}>{plural(review.findings.length, 'finding')}, as posted on the pull request.</p>
      <Findings
        findings={review.findings.map((finding) => ({
          ...finding,
          about: `${finding.category}, found by the agent “${finding.agent}”`,
          more: <Status kind="finding" value={finding.state} />,
        }))}
      />
    </div>
  );
}
