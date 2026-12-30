import { useQuery } from '@tanstack/react-query';
import { useId, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, releasesOf, useSend } from '../api/queries';
import type { Release } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { Moment, plural } from '../components/values';
import { PageHeader } from '../shell/Page';
import { mayAct, useSession } from '../shell/session';
import { ProjectPath } from './Backlog';
import styles from './Requirements.module.css';

/** The releases of a project, and the preparation of the next one. */
export function Releases() {
  const key = useParams().key ?? '';
  const releases = useQuery(queries.releases(key));
  const allowed = mayAct(useSession());
  const unknown = releases.error instanceof ApiProblem && releases.error.status === 404;
  return (
    <>
      <PageHeader
        title={unknown ? 'There is no such project' : 'Releases'}
        above={unknown ? undefined : <ProjectPath project={key} />}
      />
      {releases.data === undefined ? (
        releases.error === null ? (
          <p role="status">Loading…</p>
        ) : unknown ? (
          <p>
            Go to the <Link to="/projects">projects</Link>.
          </p>
        ) : (
          <Problem error={releases.error} />
        )
      ) : (
        <>
          {!releases.data.releasing && (
            <p className={ui.notice}>The workflow of this project says nothing about releases.</p>
          )}
          {releases.data.releasing &&
            allowed &&
            !releases.data.releases.some(({ status }) => status === 'DRAFT' || status === 'IN_SIGN_OFF') && (
              <Prepare project={key} first={!releases.data.releases.some(({ status }) => status !== 'CANCELLED')} />
            )}
          {(releases.data.releasing || releases.data.releases.length > 0) && (
            <Card title="All releases">
              {releases.data.releases.length === 0 ? (
                <p>Nobody has prepared one yet.</p>
              ) : (
                <ul className={ui.list}>
                  {releases.data.releases.map((release) => (
                    <li key={release.number} className={styles.item}>
                      <div className={styles.what}>
                        <Link to={`/projects/${key}/releases/${String(release.number)}`} className={styles.title}>
                          <Untrusted text={release.version} />
                        </Link>
                        <p className={ui.muted}>
                          {plural(release.workItems.length, 'work item')} · by {release.createdBy},{' '}
                          <Moment at={release.createdAt} />
                        </p>
                      </div>
                      <div className={ui.chips}>
                        <Status kind="release" value={release.status} />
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

function Prepare({ project, first }: { project: string; first: boolean }) {
  const id = useId();
  const navigate = useNavigate();
  const settings = useQuery(queries.project(project));
  const [version, setVersion] = useState('');
  const [from, setFrom] = useState<Record<string, string>>({});
  const prepare = useSend<{ version: string; from: Record<string, string> }, Release>(
    () => releasesOf(project),
    (body) => body,
    {
      once: true,
      accepted: (release) => void navigate(`/projects/${project}/releases/${String(release.number)}`),
    },
  );
  return (
    <Card title="Prepare a release">
      <form
        className={ui.form}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          prepare.send({
            version: version.trim(),
            from: Object.fromEntries(
              Object.entries(from)
                .map(([repository, commit]) => [repository, commit.trim()])
                .filter(([, commit]) => commit !== ''),
            ),
          });
        }}
      >
        <div className={ui.field}>
          <label htmlFor={`${id}-version`}>Version</label>
          <input
            id={`${id}-version`}
            value={version}
            aria-describedby={`${id}-version-hint`}
            onChange={(event) => {
              setVersion(event.target.value);
            }}
          />
          <span id={`${id}-version-hint`} className={ui.hint}>
            Letters, digits, “.”, “-” and “+”, such as 1.4.0.
          </span>
        </div>
        {(settings.data?.repositories ?? []).map((repository) => (
          <div key={repository} className={ui.field}>
            <label htmlFor={`${id}-${repository}`}>Start after, in {repository}</label>
            <input
              id={`${id}-${repository}`}
              value={from[repository] ?? ''}
              aria-describedby={`${id}-${repository}-hint`}
              onChange={(event) => {
                setFrom({ ...from, [repository]: event.target.value });
              }}
            />
            <span id={`${id}-${repository}-hint`} className={ui.hint}>
              {first
                ? 'A commit or tag. The first release of a repository needs one.'
                : 'Leave empty to start after the last signed release.'}
            </span>
          </div>
        ))}
        <p className={ui.muted}>The factory reads everything on the base branch from there to its head.</p>
        <Problem error={prepare.problem} doing="Nothing was prepared." />
        <div className={ui.actions}>
          <button type="submit" className={ui.primary} disabled={prepare.pending || version.trim() === ''}>
            Prepare
          </button>
        </div>
      </form>
    </Card>
  );
}
