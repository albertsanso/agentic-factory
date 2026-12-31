import type { Coverage, Criterion, CriterionCoverage, Specification } from '../api/types';
import { Chip, Missing, Status } from './Status';
import ui from './ui.module.css';
import { Untrusted, Words } from './Untrusted';

export type Difference =
  | { kind: 'same' }
  | { kind: 'added' }
  /** {@code before} is its text in the version before. */
  | { kind: 'changed'; before: string };

/** Compares the criteria of two versions by their IDs, which stay with a criterion that stays the same. */
export function compareCriteria(before: Criterion[], now: Criterion[]) {
  const texts = new Map(before.map(({ id, text }) => [id, text]));
  const differences = new Map<string, Difference>(
    now.map(({ id, text }) => {
      const earlier = texts.get(id);
      return [
        id,
        earlier === undefined ? { kind: 'added' } : earlier === text ? { kind: 'same' } : { kind: 'changed', before: earlier },
      ];
    }),
  );
  return { differences, removed: before.filter(({ id }) => !differences.has(id)) };
}

/** What an agent specified, in its words. {@code criteria} shows the criteria, as each page has more to say on them. */
export function SpecificationText({
  specification,
  criteria,
}: {
  specification: Specification;
  criteria: React.ReactNode;
}) {
  // The brief of a campaign has no agent: a person wrote it.
  const agentRole = specification.runId === null ? null : specification.agentRole;
  return (
    <>
      <Words text={specification.summary} agent={agentRole} />
      <h3>Acceptance criteria</h3>
      {criteria}
      <h3>Assumptions</h3>
      <Entries
        entries={specification.assumptions}
        none={agentRole === null ? 'None.' : 'None: the agent decided nothing without asking.'}
        attention
      />
      <h3>Out of scope</h3>
      <Entries entries={specification.outOfScope} none="Nothing is named." />
      {specification.designNotes.trim() !== '' && (
        <>
          <h3>Design notes</h3>
          <Words text={specification.designNotes} agent={agentRole} />
        </>
      )}
    </>
  );
}

function Entries({ entries, none, attention = false }: { entries: string[]; none: string; attention?: boolean }) {
  return entries.length === 0 ? (
    <Missing why={none} />
  ) : (
    <ul className={ui.list}>
      {entries.map((entry, index) => (
        <li key={index} className={ui.chips}>
          {attention && <Status kind="evidence" value="ATTENTION" />}
          <span>
            <Untrusted text={entry} />
          </span>
        </li>
      ))}
    </ul>
  );
}

function Name({ criterion }: { criterion: Criterion }) {
  return (
    <strong className={ui.code}>
      <Untrusted text={criterion.id} />
    </strong>
  );
}

/** The criteria of a version, with what became of those of the version {@code before}, if there was one. */
export function ComparedCriteria({ now, before }: { now: Criterion[]; before: Criterion[] | null }) {
  const compared = before === null ? null : compareCriteria(before, now);
  const same = compared !== null && compared.removed.length === 0
    && [...compared.differences.values()].every(({ kind }) => kind === 'same');
  return (
    <>
      {same && <p className={ui.muted}>The criteria are those of the version before.</p>}
      <ul className={ui.list}>
        {now.map((criterion) => {
          const difference = compared?.differences.get(criterion.id);
          return (
            <li key={criterion.id}>
              <div className={ui.chips}>
                <Name criterion={criterion} />
                {difference?.kind === 'added' && <Chip tone="blue">Added</Chip>}
                {difference?.kind === 'changed' && <Chip tone="purple">Changed</Chip>}
              </div>
              <div>
                <Untrusted text={criterion.text} />
              </div>
              {difference?.kind === 'changed' && (
                <div className={ui.muted}>
                  Before: <Untrusted text={difference.before} />
                </div>
              )}
            </li>
          );
        })}
        {compared?.removed.map((criterion) => (
          <li key={`removed ${criterion.id}`}>
            <div className={ui.chips}>
              <Name criterion={criterion} />
              <Chip tone="red">Removed</Chip>
            </div>
            <del className={ui.muted}>
              <Untrusted text={criterion.text} />
            </del>
          </li>
        ))}
      </ul>
    </>
  );
}

/** The criteria with the tests that cover them, which is what an agent says. {@code coverage} is null before that. */
export function CoveredCriteria({ criteria, coverage }: { criteria: Criterion[]; coverage: Coverage | null }) {
  return (
    <ul className={ui.list}>
      {criteria.map((criterion) => (
        <li key={criterion.id}>
          <div className={ui.chips}>
            <Name criterion={criterion} />
            <State covered={coverage?.criteria.find(({ id }) => id === criterion.id)} tested={coverage !== null} />
          </div>
          <div>
            <Untrusted text={criterion.text} />
          </div>
          <Tests covered={coverage?.criteria.find(({ id }) => id === criterion.id)} />
        </li>
      ))}
    </ul>
  );
}

function State({ covered, tested }: { covered: CriterionCoverage | undefined; tested: boolean }) {
  return tested ? <Status kind="coverage" value={covered?.state ?? 'NOT_REPORTED'} /> : <Missing why="Not tested yet" />;
}

function Tests({ covered }: { covered: CriterionCoverage | undefined }) {
  if (covered === undefined) {
    return null;
  }
  return (
    <>
      {covered.tests.length > 0 && (
        <div className={ui.code}>
          <Untrusted text={covered.tests.join(', ')} />
        </div>
      )}
      {covered.reason !== '' && (
        <div className={ui.muted}>
          <Untrusted text={covered.reason} />
        </div>
      )}
    </>
  );
}
