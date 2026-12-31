import { useRef, useState } from 'react';
import { Navigate, useNavigate } from 'react-router';
import { useSend } from '../api/queries';
import type { Campaign } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import ui from '../components/ui.module.css';
import { PageHeader } from '../shell/Page';
import { steersCampaigns, useSession } from '../shell/session';

/** What is typed, as text: an empty number leaves the default of the factory, or what there was. */
interface Entries {
  title: string;
  instructions: string;
  criteria: string;
  kind: string;
  advisory: string;
  ecosystem: string;
  name: string;
  version: string;
  text: string;
  paths: string;
  maxOpenPerProject: string;
  maxOpen: string;
  maxFailedPercent: string;
  budgetUsd: string;
  urgentReason: string;
}

function entriesOf(campaign: Campaign | null): Entries {
  const search = campaign?.search;
  return {
    title: campaign?.title ?? '',
    instructions: campaign?.instructions ?? '',
    criteria: campaign?.criteria.map(({ text }) => text).join('\n') ?? '',
    kind: search?.kind ?? 'advisory',
    advisory: search?.id ?? '',
    ecosystem: search?.ecosystem ?? 'Maven',
    name: search?.name ?? '',
    version: search?.version ?? '',
    text: search?.text ?? '',
    paths: search?.paths?.join('\n') ?? '',
    maxOpenPerProject: campaign === null ? '' : String(campaign.limits.maxOpenPerProject),
    maxOpen: campaign === null ? '' : String(campaign.limits.maxOpen),
    maxFailedPercent: campaign === null ? '' : String(campaign.limits.maxFailedPercent),
    budgetUsd: campaign?.budgetUsd === null || campaign === null ? '' : String(campaign.budgetUsd),
    urgentReason: campaign?.urgentReason ?? '',
  };
}

const lines = (text: string) =>
  text
    .split('\n')
    .map((line) => line.trim())
    .filter((line) => line !== '');

const number = (text: string) => (text.trim() === '' ? null : Number(text.trim().replace(',', '.')));

function bodyOf(entries: Entries) {
  const search =
    entries.kind === 'advisory'
      ? { kind: 'advisory', id: entries.advisory.trim() }
      : entries.kind === 'dependency'
        ? {
            kind: 'dependency',
            ecosystem: entries.ecosystem,
            name: entries.name.trim(),
            version: entries.version.trim(),
          }
        : { kind: 'text', text: entries.text, paths: lines(entries.paths) };
  return {
    title: entries.title,
    instructions: entries.instructions,
    criteria: lines(entries.criteria),
    search,
    limits: {
      maxOpenPerProject: number(entries.maxOpenPerProject),
      maxOpen: number(entries.maxOpen),
      maxFailedPercent: number(entries.maxFailedPercent),
    },
    budgetUsd: number(entries.budgetUsd),
    urgentReason: entries.urgentReason.trim() === '' ? null : entries.urgentReason,
  };
}

export function NewCampaign() {
  const navigate = useNavigate();
  if (!steersCampaigns(useSession())) {
    return <Navigate to="/campaigns" replace />;
  }
  return (
    <>
      <PageHeader title="New campaign" />
      <Card title="What should change everywhere">
        <CampaignForm
          campaign={null}
          done={(created) => {
            void navigate(`/campaigns/${created.id}`);
          }}
        />
      </Card>
    </>
  );
}

/** Describes a new campaign, or changes one that has not started. The start of work is not decided here. */
export function CampaignForm({ campaign, done }: { campaign: Campaign | null; done: (saved: Campaign) => void }) {
  const [entries, setEntries] = useState(() => entriesOf(campaign));
  // The revision that was shown when the form was opened: what another operator changed meanwhile is not overwritten.
  const [revision] = useState(campaign?.revision);
  const [missing, setMissing] = useState<keyof Entries | null>(null);
  const form = useRef<HTMLFormElement>(null);
  const saving = useSend<Record<string, unknown>, Campaign>(
    () => (campaign === null ? '/campaigns' : `/campaigns/${campaign.id}`),
    (body) => body,
    { method: campaign === null ? 'POST' : 'PUT', once: campaign === null },
  );

  function change(changed: Partial<Entries>) {
    setEntries((current) => ({ ...current, ...changed }));
  }

  function firstMissing(): keyof Entries | null {
    const needed: (keyof Entries)[] = [
      'title',
      'instructions',
      entries.kind === 'advisory' ? 'advisory' : entries.kind === 'dependency' ? 'name' : 'text',
    ];
    return needed.find((name) => entries[name].trim() === '') ?? null;
  }

  function field(name: keyof Entries, label: string, hint?: string, rows = false) {
    const props = {
      id: `campaign-${name}`,
      name,
      value: entries[name],
      'aria-invalid': missing === name,
      'aria-describedby': `campaign-${name}-missing${hint === undefined ? '' : ` campaign-${name}-hint`}`,
    };
    return (
      <div className={ui.field}>
        <label htmlFor={props.id}>{label}</label>
        {rows ? (
          <textarea
            {...props}
            onChange={(event) => {
              change({ [name]: event.target.value });
            }}
          />
        ) : (
          <input
            {...props}
            autoComplete="off"
            onChange={(event) => {
              change({ [name]: event.target.value });
            }}
          />
        )}
        <span id={`campaign-${name}-missing`} className={ui.wrong} aria-live="polite">
          {missing === name && 'This is needed.'}
        </span>
        {hint !== undefined && (
          <span id={`campaign-${name}-hint`} className={ui.hint}>
            {hint}
          </span>
        )}
      </div>
    );
  }

  function choice(name: 'kind' | 'ecosystem', label: string, options: [value: string, words: string][]) {
    return (
      <div className={ui.field}>
        <label htmlFor={`campaign-${name}`}>{label}</label>
        <select
          id={`campaign-${name}`}
          value={entries[name]}
          onChange={(event) => {
            change({ [name]: event.target.value });
          }}
        >
          {options.map(([value, words]) => (
            <option key={value} value={value}>
              {words}
            </option>
          ))}
        </select>
      </div>
    );
  }

  return (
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
        saving.send({ ...bodyOf(entries), ...(revision === undefined ? {} : { revision }) }, done);
      }}
    >
      {field('title', 'Title')}
      {field('instructions', 'Instructions', 'Each repository gets them, and no specification is written for most.', true)}
      {field('criteria', 'Acceptance criteria', 'One on each line. The start needs at least one.', true)}
      {choice('kind', 'What makes a repository affected', [
        ['advisory', 'A known vulnerability'],
        ['dependency', 'A dependency'],
        ['text', 'A text in its files'],
      ])}
      {entries.kind === 'advisory' && field('advisory', 'CVE or GHSA ID')}
      {entries.kind === 'dependency' && (
        <>
          {choice('ecosystem', 'Ecosystem', [
            ['Maven', 'Maven'],
            ['npm', 'npm'],
          ])}
          {field('name', 'Name of the dependency', 'For Maven as groupId:artifactId.')}
          {field('version', 'Version that is not affected', 'Leave it empty if any version is affected.')}
        </>
      )}
      {entries.kind === 'text' && (
        <>
          {field('text', 'Text', 'One line, searched as it is and not as a pattern.')}
          {field('paths', 'Path patterns', 'One on each line, such as **/*.java. None searches every file.', true)}
        </>
      )}
      {field('maxOpenPerProject', 'Open work per project at most', 'Empty keeps the default, 3.')}
      {field('maxOpen', 'Open work in all at most', 'Empty keeps the default, 10.')}
      {field('maxFailedPercent', 'Failures that stop it, in percent', 'Empty keeps the default, 30.')}
      {field('budgetUsd', 'Budget in USD', 'Empty for none.')}
      {field('urgentReason', 'Why it cannot wait for an iteration', 'Needed only where a project requires iterations.')}
      <Problem error={saving.problem} doing="This was not saved." />
      <div className={ui.actions}>
        <button type="submit" className={ui.primary} disabled={saving.pending}>
          {campaign === null ? 'Create and search' : 'Save'}
        </button>
      </div>
      {campaign !== null && <p className={ui.muted}>Changing what is searched for starts all searches again.</p>}
    </form>
  );
}
