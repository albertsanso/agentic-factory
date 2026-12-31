import { useState } from 'react';
import { useSend } from '../api/queries';
import type { Campaign, CampaignRepository } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { projectName } from '../components/project';
import { onePath } from '../diff/Changes';
import { Chip, Status } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { plural } from '../components/values';
import { Decide } from './AgentActions';
import projects from './Projects.module.css';

/** What an operator has chosen on the page and not yet saved, for the revision that they saw. */
interface Choice {
  revision: number;
  targets: string[];
  pilot: string[];
}

function saved(campaign: Campaign): Choice {
  return {
    revision: campaign.revision,
    targets: campaign.repositories.filter(({ chosen }) => chosen).map(({ name }) => name),
    pilot: campaign.repositories.filter(({ pilot }) => pilot).map(({ name }) => name),
  };
}

/** The search of a campaign that has not started, and the choice of its repositories and pilot, and its start. */
export function CampaignRepositories({ campaign, steers }: { campaign: Campaign; steers: boolean }) {
  const [edited, setEdited] = useState<Choice | null>(null);
  const choice = edited ?? saved(campaign);
  const saving = useSend<Choice, Campaign>(
    () => `/campaigns/${campaign.id}/targets`,
    (body) => body,
    { method: 'PUT' },
  );
  const searching = useSend<unknown, Campaign>(
    () => `/campaigns/${campaign.id}/search`,
    () => ({ revision: campaign.revision }),
  );
  const waiting = campaign.repositories.filter(({ search }) => search === 'WAITING').length;
  const date = campaign.repositories.find(({ vulnerabilityData }) => vulnerabilityData !== null)?.vulnerabilityData;

  function choose(name: string, part: 'targets' | 'pilot', on: boolean) {
    const without = choice[part].filter((other) => other !== name);
    const next = { ...choice, [part]: on ? [...without, name] : without };
    // The pilot is among the chosen ones.
    setEdited(
      part === 'pilot' && on
        ? { ...next, targets: [...next.targets.filter((other) => other !== name), name] }
        : part === 'targets' && !on
          ? { ...next, pilot: next.pilot.filter((other) => other !== name) }
          : next,
    );
  }

  return (
    <Card title="Repositories" waiting={steers && waiting === 0}>
      <div className={ui.stack}>
        <p role="status">
          {waiting === 0
            ? `${plural(campaign.repositories.length, 'repository', 'repositories')} searched.`
            : `Searching: ${String(campaign.repositories.length - waiting)} of ${String(campaign.repositories.length)} done.`}
        </p>
        {campaign.search.kind === 'advisory' && date !== undefined && date !== null && (
          <p className={ui.muted}>
            The vulnerability data is of {date}. A newer advisory needs a newer scanner image.
          </p>
        )}
        <ul className={ui.list}>
          {campaign.repositories.map((repository) => (
            <li key={repository.name}>
              <Repository
                repository={repository}
                steers={steers}
                chosen={choice.targets.includes(repository.name)}
                pilot={choice.pilot.includes(repository.name)}
                choose={choose}
              />
            </li>
          ))}
        </ul>
        {steers && (
          <>
            <div className={ui.actions}>
              <button
                type="button"
                className={ui.primary}
                disabled={edited === null || saving.pending}
                onClick={() => {
                  saving.send(choice, () => {
                    setEdited(null);
                  });
                }}
              >
                Save the choice
              </button>
              <button
                type="button"
                className={ui.button}
                disabled={searching.pending}
                onClick={() => {
                  searching.send({});
                }}
              >
                Search again
              </button>
              {edited === null && <Start campaign={campaign} />}
            </div>
            {edited !== null && <p className={ui.muted}>Save your choice before you start.</p>}
            <Problem error={saving.problem} doing="The choice was not saved." />
            <Problem error={searching.problem} />
          </>
        )}
      </div>
    </Card>
  );
}

function Repository({
  repository,
  steers,
  chosen,
  pilot,
  choose,
}: {
  repository: CampaignRepository;
  steers: boolean;
  chosen: boolean;
  pilot: boolean;
  choose: (name: string, part: 'targets' | 'pilot', on: boolean) => void;
}) {
  const { name, delivers } = repository;
  return (
    <div className={ui.stack}>
      <div className={ui.chips}>
        <strong>{name}</strong>
        <span className={ui.muted}>{projectName(repository.project)}</span>
        <Status kind="search" value={repository.search} />
        {repository.addedByHand && <Chip>Added by a person</Chip>}
        {repository.ownSpecification && <Chip tone="purple">Needs a specification of its own</Chip>}
        {!steers && repository.chosen && <Chip>Chosen</Chip>}
        {!steers && repository.pilot && <Chip>Pilot</Chip>}
      </div>
      {repository.searchReason !== null && (
        <p className={ui.muted}>
          <Untrusted text={repository.searchReason} />
        </p>
      )}
      {repository.matches.length > 0 && (
        <ul>
          {repository.matches.map((match, index) => (
            <li key={index} className={ui.code}>
              {onePath(match.path)}
              {match.name !== '' && (
                <>
                  {': '}
                  <Untrusted text={match.name} />{' '}
                  {match.version === '' ? '(version unknown)' : <Untrusted text={match.version} />}
                </>
              )}
            </li>
          ))}
          {repository.moreMatches && <li className={ui.muted}>And more.</li>}
        </ul>
      )}
      {steers &&
        (delivers ? (
          <div className={ui.chips}>
            <label className={projects.choice}>
              <input
                type="checkbox"
                aria-label={`Choose ${name}`}
                checked={chosen}
                onChange={(event) => {
                  choose(name, 'targets', event.target.checked);
                }}
              />
              Choose
            </label>
            <label className={projects.choice}>
              <input
                type="checkbox"
                aria-label={`In the pilot: ${name}`}
                checked={pilot}
                onChange={(event) => {
                  choose(name, 'pilot', event.target.checked);
                }}
              />
              Pilot
            </label>
          </div>
        ) : (
          <p className={ui.muted}>It cannot be chosen.</p>
        ))}
    </div>
  );
}

/** Says everything that starting does before it does it. */
function Start({ campaign }: { campaign: Campaign }) {
  const chosen = campaign.repositories.filter(({ chosen: is }) => is);
  const pilot = chosen.filter(({ pilot: is }) => is).map(({ name }) => name);
  const own = chosen.filter(({ ownSpecification }) => ownSpecification).map(({ name }) => name);
  const { maxOpenPerProject, maxOpen, maxFailedPercent } = campaign.limits;
  return (
    <Decide
      decision={{
        name: 'Start the campaign',
        title: 'Start the campaign',
        effect: (
          <>
            <p>
              <strong>Starting approves the brief</strong>: you become the requester of every work item, and can approve
              no change of it.
            </p>
            <p>
              {plural(chosen.length, 'repository', 'repositories')} chosen. The pilot starts first:{' '}
              {pilot.length === 0 ? 'none' : pilot.join(', ')}.
            </p>
            <p>
              At most {maxOpenPerProject} open per project and {maxOpen} in all. It stops above {maxFailedPercent}% of
              failures
              {campaign.budgetUsd === null ? '' : ` or a cost of $${String(campaign.budgetUsd)}`}.
            </p>
            {own.length > 0 && <p>These need a specification of their own, which you approve: {own.join(', ')}.</p>}
            {campaign.projectsRequiringReason.length > 0 && (
              <p>
                These projects require iterations: {campaign.projectsRequiringReason.map(projectName).join(', ')}. The
                reason: {campaign.urgentReason ?? 'none is given yet, so the start is refused'}.
              </p>
            )}
          </>
        ),
        path: `/campaigns/${campaign.id}/start`,
        body: () => ({ revision: campaign.revision }),
      }}
    />
  );
}
