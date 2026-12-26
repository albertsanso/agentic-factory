import type { UseQueryResult } from '@tanstack/react-query';
import type { Task, Usage } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Missing, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted, Words } from '../components/Untrusted';
import { readsRuns, useSession } from '../shell/session';
import { RunId } from './RunId';

/** The tasks that the work was split into. Only for work whose workflow has a stage that runs them. */
export function Tasks({ query, blocked, usage }: { query: UseQueryResult<Task[]>; blocked: boolean; usage?: Usage }) {
  return (
    <Card title="Tasks">
      <Loaded query={query}>
        {(tasks) =>
          tasks.length === 0 ? (
            <Missing why="The work is not split into tasks yet." />
          ) : (
            <>
              {!blocked && tasks.some(({ state }) => state === 'BLOCKED') && (
                <p className={ui.notice}>
                  A task is blocked. The work can be answered or retried once the other tasks have ended.
                </p>
              )}
              <ul className={ui.list}>
                {tasks.map((task) => (
                  <TaskEntry key={task.id} task={task} tasks={tasks} usage={usage} />
                ))}
              </ul>
            </>
          )
        }
      </Loaded>
    </Card>
  );
}

function TaskEntry({ task, tasks, usage }: { task: Task; tasks: Task[]; usage: Usage | undefined }) {
  const links = readsRuns(useSession());
  const missing = task.dependsOn.filter((id) => tasks.find((other) => other.id === id)?.state !== 'DONE');
  return (
    <li className={ui.stack}>
      <div className={ui.row}>
        <h3>
          {task.id} <Untrusted text={task.title} />
        </h3>
        <Status kind="task" value={task.state} />
      </div>
      {task.state === 'WAITING' && (
        <p>{missing.length > 0 ? `Waits for ${missing.join(', ')}.` : 'Can start as soon as there is a free place.'}</p>
      )}
      {task.reason !== null && <Words text={task.reason} />}
      <p className={ui.muted}>
        {task.criteria.length === 0
          ? 'Serves no acceptance criterion of its own'
          : `Serves ${task.criteria.join(', ')}`}
        {task.dependsOn.length > 0 && ` · builds on ${task.dependsOn.join(', ')}`}
      </p>
      {task.runs.length > 0 && (
        <ul className={ui.list} aria-label={`Runs of ${task.id}`}>
          {task.runs.map((run) => {
            const known = usage?.runs.find(({ runId }) => runId === run);
            return (
              <li key={run} className={ui.row}>
                <RunId id={run} link={links} />
                {known !== undefined && <Status kind="run" value={known.status} />}
              </li>
            );
          })}
        </ul>
      )}
    </li>
  );
}
