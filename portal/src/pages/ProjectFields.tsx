import { useQuery } from '@tanstack/react-query';
import { useId } from 'react';
import { queries } from '../api/queries';
import type { SetupProblem, TemplateStage, WorkflowTemplate, WorkflowTemplates } from '../api/types';
import { Loaded } from '../components/Card';
import { rolesFromTiers } from '../components/project';
import { Missing } from '../components/Status';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import { usd } from '../components/values';
import type { Entries } from './projectForm';
import styles from './Projects.module.css';

type Change = (changes: Partial<Entries>) => void;

/** What the API says about a step. Read out as soon as it is there. */
export function StepProblems({ problems, warnings = [] }: { problems: SetupProblem[]; warnings?: SetupProblem[] }) {
  return (
    <div role="alert">
      {problems.length > 0 && (
        <div className={ui.problem}>
          <strong>This is missing or cannot be:</strong>
          <Messages of={problems} />
        </div>
      )}
      {warnings.length > 0 && (
        <div className={ui.notice}>
          <strong>You can go on, but:</strong>
          <Messages of={warnings} />
        </div>
      )}
    </div>
  );
}

function Messages({ of }: { of: SetupProblem[] }) {
  return (
    <ul className={styles.problems}>
      {of.map(({ message }) => (
        <li key={message}>
          <Untrusted text={message} />
        </li>
      ))}
    </ul>
  );
}

export function Basics({ entries, change }: { entries: Entries; change: Change }) {
  const id = useId();
  const found = useQuery(queries.templates(''));
  return (
    <>
      <div className={ui.field}>
        <label htmlFor={`${id}-name`}>Name</label>
        <input
          id={`${id}-name`}
          value={entries.name}
          maxLength={100}
          autoComplete="off"
          onChange={(event) => {
            change({ name: event.target.value });
          }}
        />
      </div>
      <Loaded query={found}>
        {(data) => (
          <fieldset className={styles.group}>
            <legend>Risk class</legend>
            {data.riskClasses.length === 0 && <NoClasses found={data} />}
            {data.riskClasses.map((riskClass) => (
              <div key={riskClass.name}>
                <label className={styles.choice}>
                  <input
                    type="radio"
                    name={`${id}-class`}
                    checked={entries.riskClass === riskClass.name}
                    aria-describedby={`${id}-${riskClass.name}`}
                    onChange={() => {
                      change({ riskClass: riskClass.name });
                    }}
                  />
                  <strong>{riskClass.name}</strong>
                </label>
                <span id={`${id}-${riskClass.name}`} className={ui.muted}>
                  {asks(riskClass)}
                </span>
              </div>
            ))}
          </fieldset>
        )}
      </Loaded>
      <div className={styles.budgets}>
        <Budget label="Budget of a work item in US dollars" value={entries.workItemBudget} set={(workItemBudget) => { change({ workItemBudget }); }} />
        <Budget label="Budget of a run in US dollars" value={entries.runBudget} set={(runBudget) => { change({ runBudget }); }} />
      </div>
    </>
  );
}

function NoClasses({ found }: { found: WorkflowTemplates }) {
  return (
    <p className={ui.notice}>
      The active policy version {found.policy} defines no risk class, so no project can be set up yet.{' '}
      {found.policiesWithClasses[0] === undefined
        ? 'A policy version with risk classes must be published and activated first.'
        : `Somebody with the approver role security must first activate a version that has some, such as ${found.policiesWithClasses[0]}.`}
    </p>
  );
}

function asks(riskClass: WorkflowTemplates['riskClasses'][number]): string {
  const demands = [
    ...(Object.keys(riskClass.approvals).length === 0 ? [] : [`approval by ${rolesFromTiers(riskClass.approvals)}`]),
    ...(riskClass.specification ? ['an approved specification'] : []),
    ...(riskClass.checks.length === 0 ? [] : [`the checks ${riskClass.checks.join(', ')}`]),
  ];
  return demands.length === 0 ? 'Asks for nothing more than every change needs' : `Also asks for ${demands.join('; ')}`;
}

function Budget({ label, value, set }: { label: string; value: string; set: (value: string) => void }) {
  const id = useId();
  return (
    <div className={ui.field}>
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        value={value}
        inputMode="decimal"
        autoComplete="off"
        aria-describedby={`${id}-hint`}
        onChange={(event) => {
          set(event.target.value);
        }}
      />
      <span id={`${id}-hint`} className={ui.hint}>
        Left empty, the default of the factory applies.
      </span>
    </div>
  );
}

export function Template({ entries, change }: { entries: Entries; change: Change }) {
  const found = useQuery(queries.templates(entries.riskClass));
  const people = useQuery(queries.people);
  return (
    <Loaded query={found}>
      {(data) => {
        const roles = new Set([
          ...data.templates.flatMap((template) => Object.keys(template.approvals)),
          ...(people.data ?? []).flatMap((person) => person.approverRoles),
          ...Object.keys(entries.approvals),
        ]);
        return (
          <>
            <fieldset className={styles.group}>
              <legend>Workflow template</legend>
              {!data.templates.some((template) => template.workflow === entries.workflow) && entries.workflow !== '' && (
                <p className={ui.notice}>The project follows {entries.workflow}, which can no longer be chosen.</p>
              )}
              <div className={styles.templates}>
                {data.templates.map((template) => (
                  <TemplateChoice
                    key={template.workflow}
                    template={template}
                    chosen={entries.workflow === template.workflow}
                    choose={() => {
                      change({ workflow: template.workflow });
                    }}
                  />
                ))}
              </div>
            </fieldset>
            <fieldset className={styles.group}>
              <legend>Approvals that the project adds</legend>
              <p className={ui.muted}>
                They apply besides those shown with the template. A project can ask for more, and never for less.
              </p>
              <div className={styles.budgets}>
                {[...roles].sort().map((role) => (
                  <AddedApproval key={role} role={role} entries={entries} change={change} />
                ))}
              </div>
            </fieldset>
          </>
        );
      }}
    </Loaded>
  );
}

function AddedApproval({ role, entries, change }: { role: string; entries: Entries; change: Change }) {
  const id = useId();
  return (
    <div className={ui.field}>
      <label htmlFor={id}>{role}</label>
      <select
        id={id}
        value={entries.approvals[role] ?? ''}
        onChange={(event) => {
          const others = Object.fromEntries(Object.entries(entries.approvals).filter(([other]) => other !== role));
          change({
            approvals: event.target.value === '' ? others : { ...others, [role]: Number(event.target.value) },
          });
        }}
      >
        <option value="">Nothing added</option>
        {[1, 2, 3].map((tier) => (
          <option key={tier} value={tier}>
            From tier {tier}
          </option>
        ))}
      </select>
    </div>
  );
}

function TemplateChoice({
  template,
  chosen,
  choose,
}: {
  template: WorkflowTemplate;
  chosen: boolean;
  choose: () => void;
}) {
  const id = useId();
  return (
    <div className={styles.template}>
      <label className={styles.choice}>
        <input
          type="radio"
          name="workflow-template"
          checked={chosen}
          disabled={!template.choosable}
          aria-describedby={`${id}-use ${id}-reasons`}
          onChange={choose}
        />
        <strong>{template.title === null ? template.workflow : `${template.title} (${template.workflow})`}</strong>
      </label>
      <p id={`${id}-use`}>{template.use ?? <Missing why="Its use is not described." />}</p>
      <div id={`${id}-reasons`}>
        {template.reasons.map((reason) => (
          <p key={reason} className={ui.wrong}>
            <Untrusted text={reason} />
          </p>
        ))}
      </div>
      <dl>
        <dt>{template.stages.length === 1 ? 'One stage' : `${String(template.stages.length)} stages`}</dt>
        <dd>{template.stages.map(({ id: stage }) => stage).join(', ')}</dd>
        <dt>People decide</dt>
        <dd>{gates(template.stages)}</dd>
        <dt>A change needs, with the policy and the risk class</dt>
        <dd>{rolesFromTiers(template.approvals) || 'nobody'}</dd>
        <dt>Without a person</dt>
        <dd>
          {template.approvalFrom === null
            ? 'changes of every tier'
            : `only changes below tier ${String(template.approvalFrom)}`}
        </dd>
        <dt>Checks of the factory</dt>
        <dd>{template.checks.length === 0 ? <Missing why="None" /> : template.checks.join(', ')}</dd>
      </dl>
    </div>
  );
}

function gates(stages: TemplateStage[]): string {
  const asking = stages.flatMap(({ id, gate }) =>
    gate === null
      ? []
      : [
          'requester' in gate
            ? `after ${id}: the requester, about the specification`
            : `after ${id}: ${rolesFromTiers(gate)}`,
        ],
  );
  return asking.length === 0 ? 'only where the policy asks' : asking.join('; ');
}

/** {@code own} are the repositories that the project has already. */
export function People({ entries, change, own = [] }: { entries: Entries; change: Change; own?: string[] }) {
  const id = useId();
  const projects = useQuery(queries.projects);
  const people = useQuery(queries.people);
  const templates = useQuery(queries.templates(entries.riskClass));
  const free = projects.data?.setup?.repositoriesWithoutProject;
  const repositories = [...new Set([...(free ?? []), ...own, ...entries.repositories])].sort();
  const required = templates.data?.templates.find((template) => template.workflow === entries.workflow)?.approvals;
  const template = templates.data?.templates.find((candidate) => candidate.workflow === entries.workflow);
  const ofScope = [...(template?.iterations.scopeApprovers ?? []), ...(template?.iterations.changeApprovers ?? [])];
  const ofRelease = template?.release?.approvers ?? [];
  const roles = [
    ...new Set([
      ...Object.keys(required ?? {}),
      ...ofScope,
      ...ofRelease,
      ...Object.keys(entries.approvals),
      ...Object.keys(entries.approvers),
    ]),
  ].sort();

  function toggle(list: string[], name: string): string[] {
    return list.includes(name) ? list.filter((other) => other !== name) : [...list, name].sort();
  }

  return (
    <>
      <fieldset className={styles.group}>
        <legend>Repositories</legend>
        {projects.data === undefined && projects.error === null && <p role="status">Loading…</p>}
        {free === null && <Missing why="The repositories without a project cannot be asked for at the moment." />}
        {projects.data !== undefined && repositories.length === 0 && (
          <p>Every configured repository belongs to a project already.</p>
        )}
        {repositories.map((repository) => (
          <label key={repository} className={styles.choice}>
            <input
              type="checkbox"
              checked={entries.repositories.includes(repository)}
              onChange={() => {
                change({ repositories: toggle(entries.repositories, repository) });
              }}
            />
            {repository}
          </label>
        ))}
      </fieldset>
      <Loaded query={people}>
        {(everybody) => {
          // Somebody who was removed from the users is still named, so that they can be taken out.
          const known = new Map(everybody.map((person) => [person.name, person.approverRoles]));
          const names = [...new Set([...known.keys(), ...entries.members])].sort();
          return (
            <>
              <fieldset className={styles.group}>
                <legend>Members</legend>
                <p className={ui.muted}>They see the work of the project and submit intents to it.</p>
                {names.map((name, index) => (
                  <div key={name} className={ui.row}>
                    <label className={styles.choice}>
                      <input
                        type="checkbox"
                        checked={entries.members.includes(name)}
                        aria-describedby={`${id}-${String(index)}`}
                        onChange={() => {
                          const members = toggle(entries.members, name);
                          change({
                            members,
                            // Only members approve.
                            approvers: Object.fromEntries(
                              Object.entries(entries.approvers).map(([role, approving]) => [
                                role,
                                approving.filter((person) => members.includes(person)),
                              ]),
                            ),
                          });
                        }}
                      />
                      {name}
                    </label>
                    <span id={`${id}-${String(index)}`} className={ui.muted}>
                      {known.has(name) ? known.get(name)?.join(', ') : 'is no user any more'}
                    </span>
                  </div>
                ))}
              </fieldset>
              {roles.length === 0 && <p className={ui.muted}>Choose a template to see which approvers it needs.</p>}
              {roles.map((role) => {
                const able = entries.members.filter(
                  (name) => known.get(name)?.includes(role) || entries.approvers[role]?.includes(name),
                );
                return (
                  <fieldset key={role} className={styles.group}>
                    <legend>
                      Approve as {role}
                      {needed(role, required, entries.approvals)}
                      {ofScope.includes(role) && ', needed for the scope of iterations'}
                      {ofRelease.includes(role) && ', needed for the sign-off of releases'}
                    </legend>
                    {able.length === 0 && (
                      <p className={ui.muted}>No member has this role. The users file of the factory gives it.</p>
                    )}
                    {able.map((name) => (
                      <label key={name} className={styles.choice}>
                        <input
                          type="checkbox"
                          checked={entries.approvers[role]?.includes(name) ?? false}
                          onChange={() => {
                            change({
                              approvers: { ...entries.approvers, [role]: toggle(entries.approvers[role] ?? [], name) },
                            });
                          }}
                        />
                        {name}
                      </label>
                    ))}
                  </fieldset>
                );
              })}
            </>
          );
        }}
      </Loaded>
    </>
  );
}

/** Whether the factory merges low-risk changes by itself, and what that means, said before it is saved. */
export function Merging({ entries, change }: { entries: Entries; change: Change }) {
  const id = useId();
  return (
    <fieldset className={styles.group}>
      <legend>Merging without a person</legend>
      <label className={styles.choice}>
        <input
          type="checkbox"
          checked={entries.merges}
          aria-describedby={`${id}-means`}
          onChange={(event) => {
            change({ merges: event.target.checked });
          }}
        />
        Let the factory merge low-risk changes by itself
      </label>
      <p id={`${id}-means`} className={ui.muted}>
        Only a change that every check passed, that has no open finding of medium severity or higher and that no person
        touched merges, and only in a repository whose settings name its checks. Allowing it, raising the tier and
        lowering the share need an operator who is also a security approver.
      </p>
      {entries.merges && (
        <>
          <div className={ui.field}>
            <label htmlFor={`${id}-tier`}>Highest tier that merges</label>
            <select
              id={`${id}-tier`}
              value={entries.mergeTier}
              aria-describedby={`${id}-tiers`}
              onChange={(event) => {
                change({ mergeTier: Number(event.target.value) });
              }}
            >
              <option value={0}>Tier 0</option>
              <option value={1}>Tier 1</option>
            </select>
            <span id={`${id}-tiers`} className={ui.hint}>
              {entries.mergeTier === 0
                ? 'Changes that the active policy rates tier 0 merge: under the policy that ships, documentation and tests.'
                : 'Changes that the active policy rates tier 0 or 1 merge. The policy that ships rates nothing tier 1, and a stage that only judges the change is needed.'}
            </span>
          </div>
          <div className={ui.field}>
            <label htmlFor={`${id}-share`}>Share of merges that a code owner reviews afterwards, in per cent</label>
            <input
              id={`${id}-share`}
              inputMode="numeric"
              autoComplete="off"
              value={entries.reviewShare}
              onChange={(event) => {
                change({ reviewShare: event.target.value });
              }}
            />
          </div>
        </>
      )}
    </fieldset>
  );
}

/** Whether the project works in iterations, and what each may take. Only what the template allows can be chosen. */
export function Iterations({
  entries,
  change,
  usualCost = null,
}: {
  entries: Entries;
  change: Change;
  /** What a work item of the project cost lately, or null if nobody knows. */
  usualCost?: number | null;
}) {
  const id = useId();
  const templates = useQuery(queries.templates(entries.riskClass));
  const template = templates.data?.templates.find((candidate) => candidate.workflow === entries.workflow);
  const rules = template?.iterations;
  const noTimebox = rules?.possible === false;
  const noFlow = rules?.required === true;
  return (
    <>
      <fieldset className={styles.group}>
        <legend>How the project works through its requirements</legend>
        <label className={styles.choice}>
          <input
            type="radio"
            name={`${id}-mode`}
            checked={!entries.timeboxed}
            disabled={noFlow && entries.timeboxed}
            aria-describedby={`${id}-flow`}
            onChange={() => {
              change({ timeboxed: false });
            }}
          />
          <strong>Continuous flow</strong>
        </label>
        <span id={`${id}-flow`} className={noFlow ? ui.wrong : ui.muted}>
          {noFlow
            ? `${entries.workflow} requires iterations.`
            : 'People start each requirement when they want to.'}
        </span>
        <label className={styles.choice}>
          <input
            type="radio"
            name={`${id}-mode`}
            checked={entries.timeboxed}
            disabled={noTimebox && !entries.timeboxed}
            aria-describedby={`${id}-boxed`}
            onChange={() => {
              change({ timeboxed: true });
            }}
          />
          <strong>Timeboxed iterations</strong>
        </label>
        <span id={`${id}-boxed`} className={noTimebox ? ui.wrong : ui.muted}>
          {noTimebox
            ? `${entries.workflow} writes no specification, so nothing would link requirements to tests.`
            : rules === undefined || rules.scopeApprovers.length === 0
              ? 'The work of an iteration starts together, once a person starts it. Nobody has to approve its scope.'
              : `The work of an iteration starts together, once its scope is approved by ${rules.scopeApprovers.join(' and ')}.`}
        </span>
      </fieldset>
      {entries.timeboxed && (
        <>
          <div className={styles.budgets}>
            <Amount label="Length in weeks" value={entries.weeks} set={(weeks) => { change({ weeks }); }} />
            <Amount
              label="Review time of an iteration in hours"
              hint="What people have for specifications and changes, together."
              value={entries.reviewHours}
              set={(reviewHours) => { change({ reviewHours }); }}
            />
            <Amount
              label="Agent budget of an iteration in US dollars"
              hint="A limit for the plan. It stops no agent: the budgets of work items and runs do."
              value={entries.agentBudget}
              set={(agentBudget) => { change({ agentBudget }); }}
            />
          </div>
          <div className={styles.budgets}>
            <Amount
              label="Review time of a work item in minutes"
              hint="What to expect. The factory sees how long something waited, and not how long somebody read."
              value={entries.reviewMinutes}
              set={(reviewMinutes) => { change({ reviewMinutes }); }}
            />
            <Amount
              label="Cost of a work item in US dollars"
              hint={
                usualCost === null
                  ? 'What to expect. Left empty, it is the budget of a work item.'
                  : `What to expect. Left empty, it is the budget of a work item. Half of the last ones cost less than ${usd(usualCost)}.`
              }
              value={entries.costPerWorkItem}
              set={(costPerWorkItem) => { change({ costPerWorkItem }); }}
            />
          </div>
        </>
      )}
    </>
  );
}

function Amount({
  label,
  hint,
  value,
  set,
}: {
  label: string;
  hint?: string;
  value: string;
  set: (value: string) => void;
}) {
  const id = useId();
  return (
    <div className={ui.field}>
      <label htmlFor={id}>{label}</label>
      <input
        id={id}
        value={value}
        inputMode="decimal"
        autoComplete="off"
        aria-describedby={hint === undefined ? undefined : `${id}-hint`}
        onChange={(event) => {
          set(event.target.value);
        }}
      />
      {hint !== undefined && (
        <span id={`${id}-hint`} className={ui.hint}>
          {hint}
        </span>
      )}
    </div>
  );
}

function needed(role: string, required: Record<string, number> | undefined, added: Record<string, number>): string {
  const tiers = [required?.[role], added[role]].filter((tier) => tier !== undefined);
  return tiers.length === 0 ? '' : `, needed from tier ${String(Math.min(...tiers))}`;
}
