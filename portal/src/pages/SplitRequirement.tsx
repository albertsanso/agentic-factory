import { useQuery } from '@tanstack/react-query';
import { useId, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries, requirementsOf, useSend } from '../api/queries';
import type { Requirement, Slice } from '../api/types';
import { Card, Loaded } from '../components/Card';
import { Problem } from '../components/Problem';
import { Chip } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { PageHeader } from '../shell/Page';
import { ProjectPath } from './Backlog';
import { unusedId } from './RequirementForm';
import styles from './Requirements.module.css';

const MAX_SLICES = 10;

export function SplitRequirement() {
  const { key = '', number = '' } = useParams();
  const requirement = useQuery(queries.requirement(key, number));
  return <Loaded query={requirement}>{(data) => <Split project={key} requirement={data} />}</Loaded>;
}

type Entry = Slice & { key: number };

function Split({ project, requirement: current }: { project: string; requirement: Requirement }) {
  // As it was when the entries began: its revision says so when they are saved, and a later one is refused.
  const [requirement] = useState(current);
  const { summary, criteria } = requirement;
  const page = `/projects/${project}/requirements/${String(summary.number)}`;
  const [slices, setSlices] = useState<Entry[]>(() => requirement.pieces.map(({ slice }, key) => ({ ...slice, key })));
  const nextKey = useRef(slices.length);
  const navigate = useNavigate();
  const splitting = useSend<object, Requirement>(
    () => `${requirementsOf(project)}/${String(summary.number)}/versions/${String(summary.version)}/split`,
    (body) => body,
    { method: 'PUT', once: true },
  );
  const subject = splitting.problem instanceof ApiProblem ? splitting.problem.subject : null;
  const atCriterion = criteria.some(({ id }) => id === subject);
  const header = (
    <PageHeader
      title={`Split ${String(summary.number)} into work items`}
      above={
        <ProjectPath project={project}>
          <Link to={page}>{summary.number}</Link>
        </ProjectPath>
      }
    />
  );
  if (!requirement.actions.includes('SPLIT')) {
    return (
      <>
        {header}
        <p className={ui.notice}>It cannot be split now: its work has started, it has no criteria, or you only read here.</p>
      </>
    );
  }

  function change(key: number, changed: Partial<Slice>) {
    splitting.forget();
    setSlices((entries) => entries.map((entry) => (entry.key === key ? { ...entry, ...changed } : entry)));
  }

  return (
    <>
      {header}
      <form
        className={ui.stack}
        noValidate
        onSubmit={(event) => {
          event.preventDefault();
          splitting.send(
            { revision: requirement.revision, slices: slices.map(({ id, title, text, criteria: serves, dependsOn }) => ({ id, title, text, criteria: serves, dependsOn })) },
            () => {
              void navigate(page);
            },
          );
        }}
      >
        <Card title="Criteria">
          <ul className={ui.list}>
            {criteria.map((criterion) => {
              const serving = slices.filter((slice) => slice.criteria.includes(criterion.id)).map(({ id }) => id);
              return (
                <li key={criterion.id} className={styles.criterion}>
                  <span>
                    <strong className={ui.code}>{criterion.id}</strong> <Untrusted text={criterion.text} />
                  </span>
                  <span className={ui.chips}>
                    {serving.length > 0 ? (
                      <Chip>Served by {serving.join(', ')}</Chip>
                    ) : criterion.covered ? (
                      <Chip tone="green">Covered already</Chip>
                    ) : (
                      <Chip tone="amber">No work item serves it</Chip>
                    )}
                  </span>
                  {subject === criterion.id && <Problem error={splitting.problem} doing="The split was not saved." />}
                </li>
              );
            })}
          </ul>
        </Card>
        {slices.map((slice) => (
          <SliceFields
            key={slice.key}
            slice={slice}
            others={slices.filter(({ key }) => key !== slice.key).map(({ id }) => id)}
            criteria={criteria.map(({ id }) => id)}
            wrong={subject === slice.id}
            change={(changed) => {
              change(slice.key, changed);
            }}
            remove={
              slices.length === 1
                ? null
                : () => {
                    splitting.forget();
                    setSlices(
                      slices
                        .filter(({ key }) => key !== slice.key)
                        .map((other) => ({ ...other, dependsOn: other.dependsOn.filter((id) => id !== slice.id) })),
                    );
                  }
            }
          />
        ))}
        {!atCriterion && <Problem error={splitting.problem} doing="The split was not saved." />}
        <div className={ui.actions}>
          <button
            type="button"
            className={ui.button}
            disabled={slices.length >= MAX_SLICES}
            onClick={() => {
              const key = nextKey.current++;
              setSlices([
                ...slices,
                { key, id: unusedId(slices, 'S'), title: '', text: '', criteria: [], dependsOn: [] },
              ]);
            }}
          >
            Add a work item
          </button>
          <button type="submit" className={ui.primary} disabled={splitting.pending}>
            {splitting.pending ? 'Saving…' : 'Save the split'}
          </button>
          <Link to={page} className={ui.button}>
            Cancel
          </Link>
        </div>
        <p className={ui.muted}>
          At most {MAX_SLICES}. Let work items that change the same code wait for each other, so that they do not
          conflict.
        </p>
      </form>
    </>
  );
}

function SliceFields({
  slice,
  others,
  criteria,
  wrong,
  change,
  remove,
}: {
  slice: Slice;
  others: string[];
  criteria: string[];
  wrong: boolean;
  change: (changed: Partial<Slice>) => void;
  /** Null for the only one. */
  remove: (() => void) | null;
}) {
  const id = useId();
  return (
    <fieldset className={`${styles.entry ?? ''}`}>
      <legend>Work item {slice.id}</legend>
      <div className={ui.field}>
        <label htmlFor={`${id}-title`}>Title</label>
        <input
          id={`${id}-title`}
          value={slice.title}
          maxLength={200}
          autoComplete="off"
          aria-invalid={wrong}
          onChange={(event) => {
            change({ title: event.target.value });
          }}
        />
      </div>
      <div className={ui.field}>
        <label htmlFor={`${id}-text`}>What to do</label>
        <textarea
          id={`${id}-text`}
          value={slice.text}
          rows={3}
          onChange={(event) => {
            change({ text: event.target.value });
          }}
        />
      </div>
      <Choices
        legend="Serves"
        all={criteria}
        chosen={slice.criteria}
        choose={(chosen) => {
          change({ criteria: chosen });
        }}
      />
      {others.length > 0 && (
        <Choices
          legend="Waits for"
          all={others}
          chosen={slice.dependsOn}
          choose={(chosen) => {
            change({ dependsOn: chosen });
          }}
        />
      )}
      {remove !== null && (
        <div>
          <button type="button" className={ui.button} aria-label={`Remove work item ${slice.id}`} onClick={remove}>
            Remove
          </button>
        </div>
      )}
    </fieldset>
  );
}

function Choices({
  legend,
  all,
  chosen,
  choose,
}: {
  legend: string;
  all: string[];
  chosen: string[];
  choose: (chosen: string[]) => void;
}) {
  return (
    <fieldset className={styles.choices}>
      <legend>{legend}</legend>
      {all.map((one) => (
        <label key={one} className={styles.choice}>
          <input
            type="checkbox"
            checked={chosen.includes(one)}
            onChange={(event) => {
              choose(all.filter((other) => (other === one ? event.target.checked : chosen.includes(other))));
            }}
          />
          {one}
        </label>
      ))}
    </fieldset>
  );
}
