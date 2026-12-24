import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { iterationsOf, queries, useSend } from '../api/queries';
import type { Iteration } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { ProjectPath } from './Backlog';
import styles from './Requirements.module.css';

/** The iterations of a project, and the beginning of the next plan. */
export function Iterations() {
  const key = useParams().key ?? '';
  const iterations = useQuery(queries.iterations(key));
  const unknown = iterations.error instanceof ApiProblem && iterations.error.status === 404;
  return (
    <>
      <PageHeader
        title={unknown ? 'There is no such project' : 'Iterations'}
        above={unknown ? undefined : <ProjectPath project={key} />}
      >
        {!unknown && (
          <Link to={`/projects/${key}/backlog`} className={ui.button}>
            Backlog
          </Link>
        )}
      </PageHeader>
      {iterations.data === undefined ? (
        iterations.error === null ? (
          <p role="status">Loading…</p>
        ) : unknown ? (
          <p>
            Go to the <Link to="/projects">projects</Link>.
          </p>
        ) : (
          <Problem error={iterations.error} />
        )
      ) : (
        <>
          {iterations.data.plannable && <PlanNext project={key} />}
          {iterations.data.reason !== null && <p className={ui.notice}>{iterations.data.reason}.</p>}
          {(iterations.data.reason === null || iterations.data.iterations.length > 0) && (
            <Card title="All iterations">
              {iterations.data.iterations.length === 0 ? (
                <p>Nobody has planned one yet.</p>
              ) : (
                <ul className={ui.list}>
                  {iterations.data.iterations.map((iteration) => (
                    <li key={iteration.number} className={styles.item}>
                      <div className={styles.what}>
                        <Link to={`/projects/${key}/iterations/${String(iteration.number)}`} className={styles.title}>
                          Iteration {iteration.number}
                        </Link>
                        <p>{iteration.goal === '' ? <Missing why="No goal" /> : <Untrusted text={iteration.goal} />}</p>
                        <p className={ui.muted}>
                          {plural(iteration.requirements, 'requirement')}
                          {iteration.startedAt !== null && (
                            <>
                              {' · started '}
                              <Moment at={iteration.startedAt} />
                            </>
                          )}
                          {iteration.closedAt !== null ? (
                            <>
                              {' · closed '}
                              <Moment at={iteration.closedAt} />
                            </>
                          ) : (
                            iteration.endsAt !== null && (
                              <>
                                {' · time until '}
                                <Moment at={iteration.endsAt} />
                              </>
                            )
                          )}
                        </p>
                      </div>
                      <div className={ui.chips}>
                        <Status kind="iteration" value={iteration.status} />
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </Card>
          )}
        </>
      )}
    </>
  );
}

function PlanNext({ project }: { project: string }) {
  const id = useId();
  const [goal, setGoal] = useState('');
  const navigate = useNavigate();
  const plan = useSend<{ goal: string }, Iteration>(
    () => iterationsOf(project),
    (body) => body,
    { once: true },
  );
  return (
    <Card title="Plan the next iteration">
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          plan.send({ goal: goal.trim() }, ({ number }) => {
            void navigate(`/projects/${project}/iterations/${String(number)}`);
          });
        }}
      >
        <div className={ui.field}>
          <label htmlFor={`${id}-goal`}>Goal</label>
          <input
            id={`${id}-goal`}
            value={goal}
            autoComplete="off"
            aria-describedby={`${id}-hint`}
            onChange={(event) => {
              setGoal(event.target.value);
            }}
          />
          <span id={`${id}-hint`} className={ui.hint}>
            What should be true at its end. An agent needs it to propose a scope, and it can be written later.
          </span>
        </div>
        <Problem error={plan.problem} doing="Nothing was planned." />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={plan.pending}>
            {plan.pending ? 'Beginning…' : 'Begin the plan'}
          </button>
        </div>
      </form>
    </Card>
  );
}
