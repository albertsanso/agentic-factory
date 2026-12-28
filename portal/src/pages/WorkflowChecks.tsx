import { Link } from 'react-router';
import type { DraftCheck, RecentWork } from '../api/types';
import { Card } from '../components/Card';
import { Chip, Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { plural, usd } from '../components/values';
import { Changes, Lines } from './workflowWords';

/** What the factory computed about the draft as it is stored. */
export function Checks({ check }: { check: DraftCheck }) {
  return (
    <>
      <Card title={`Checks of ${check.version}`} waiting={!check.publishable}>
        <div className={ui.stack}>
          <p role="status">
            <Chip tone={check.publishable ? 'green' : 'red'}>
              {check.publishable ? 'Can be published' : 'Cannot be published yet'}
            </Chip>
          </p>
          {check.problem !== null && (
            <p className={ui.problem}>
              <Untrusted text={check.problem.message} />
            </p>
          )}
          {check.violations.length > 0 && (
            <>
              <h3>Ways on which something demanded is missing</h3>
              <ul className={ui.list}>
                {check.violations.map((violation) => (
                  <li key={violation.message}>
                    <p>
                      <Untrusted text={violation.message} />
                    </p>
                    <p className={ui.muted}>The way: {violation.way.join(' → ')}</p>
                  </li>
                ))}
              </ul>
            </>
          )}
          {check.projects
            .filter((project) => project.problems.length + project.warnings.length > 0)
            .map((project) => (
              <div key={project.key}>
                <h3>Project {project.name ?? project.key}</h3>
                <Lines lines={[...project.problems, ...project.warnings]} />
              </div>
            ))}
          {check.unfit.length > 0 && (
            <>
              <h3>Risk classes that cannot choose it</h3>
              {check.unfit.map((fit) => (
                <Lines key={fit.name} lines={fit.reasons} />
              ))}
            </>
          )}
          {check.problem === null && <p>A work item has at most {plural(check.mostRuns, 'run')} without a person.</p>}
        </div>
      </Card>
      {check.asked.length > 0 && (
        <Card title="Who is asked">
          <ul className={ui.list}>
            {check.asked.map((asked) => (
              <li key={`${String(asked.tier)}/${asked.stage}`}>
                <strong>Tier {asked.tier}</strong>, after {asked.stage}:{' '}
                {[...asked.byDefinition, ...asked.byDemands.map((role) => `${role} (policy or risk class)`)].join(', ')}
              </li>
            ))}
          </ul>
        </Card>
      )}
      <Card title="Difference to the base">
        <div className={ui.stack}>
          {check.lessControl.length > 0 && (
            <>
              <h3>Less control than the base</h3>
              <Lines lines={check.lessControl} />
            </>
          )}
          <Changes changes={check.changes} />
        </div>
      </Card>
      {check.recent !== null && <Recent recent={check.recent} />}
    </>
  );
}

function Recent({ recent }: { recent: RecentWork }) {
  return (
    <Card title="Recent work, computed">
      <div className={ui.stack}>
        {recent.sample === 0 ? (
          <p>No work item has followed this workflow yet, so only the checks above can be shown.</p>
        ) : (
          <>
            <p>
              Computed from what was recorded about {plural(recent.sample, 'work item')} that ended. No agent ran, so it
              does not show how well agents do in the new process.
            </p>
            {recent.withoutAssessment > 0 && (
              <p className={ui.muted}>
                {plural(recent.withoutAssessment, 'work item')} had no risk assessment, so who would be asked is not
                known.
              </p>
            )}
            {recent.scrutiny.length === 0 ? (
              <p>The same people would have been asked.</p>
            ) : (
              <ul className={ui.list}>
                {recent.scrutiny.map((found) => (
                  <li key={found.workItem}>
                    <Link to={`/work-items/${found.workItem}`}>{found.workItem.slice(0, 8)}</Link>{' '}
                    {found.less && <Chip tone="red">Less scrutiny</Chip>} Before: {found.before.join(', ') || 'nobody'};
                    with the draft: {found.after.join(', ') || 'nobody'}
                  </li>
                ))}
              </ul>
            )}
            {recent.checksAdded.length > 0 && <p>Checks that would also run: {recent.checksAdded.join(', ')}</p>}
            {recent.checksRemoved.length > 0 && <p>Checks that would no longer run: {recent.checksRemoved.join(', ')}</p>}
            {recent.blocked.length > 0 && (
              <ul className={ui.list}>
                {recent.blocked.map((found) => (
                  <li key={found.workItem}>
                    <Link to={`/work-items/${found.workItem}`}>{found.workItem.slice(0, 8)}</Link> would have been
                    blocked: {plural(found.rounds, 'rework round')}, and the draft allows {found.allowed}.
                  </li>
                ))}
              </ul>
            )}
            {recent.estimate === null ? (
              <Missing why="No estimate" />
            ) : (
              <p>
                Estimated cost per work item: {recent.estimate.lowerBound && 'at least '}
                {usd(recent.estimate.draftUsd)} with the draft, {usd(recent.estimate.baseUsd)} with the base.
                {recent.estimate.rolesWithoutWork.length > 0 &&
                  ` A lower bound, as ${recent.estimate.rolesWithoutWork.join(', ')} did no work in these items.`}
                {recent.estimate.unpriced && ' A lower bound, as a model had no known price.'}
              </p>
            )}
          </>
        )}
      </div>
    </Card>
  );
}

