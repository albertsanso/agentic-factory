import { useId } from 'react';
import type { DraftChoices, DraftCheck, DraftStage } from '../api/types';
import ui from '../components/ui.module.css';
import { Untrusted } from '../components/Untrusted';
import projects from './Projects.module.css';
import { tiers } from './workflowWords';

type Demands = DraftCheck['demands'];

/** What a project or the policy demands of this item, with who says so; null if nobody does. */
function lockOf(demands: Demands, kind: Demands[number]['kind'], item: string | null): string | null {
  const demand = demands.find((one) => one.kind === kind && one.item === item);
  return demand === undefined
    ? null
    : `Demanded${demand.tier === null ? '' : ` ${tiers(demand.tier)}`} by ${demand.sources.join(' and ')}.`;
}

function Lock({ children }: { children: string }) {
  return (
    <span className={ui.hint}>
      <span aria-hidden="true">🔒 </span>
      <Untrusted text={children} />
    </span>
  );
}

export function StageSettings({
  stage,
  position,
  stages,
  choices,
  demands,
  onChange,
}: {
  stage: DraftStage;
  position: number;
  stages: DraftStage[];
  choices: DraftChoices;
  demands: Demands;
  onChange: (stage: DraftStage) => void;
}) {
  const number = useId();
  const earlier = stages
    .slice(0, position)
    .map((one) => one.id)
    .filter((id): id is string => id !== null);
  const upTo = stage.id === null ? earlier : [...earlier, stage.id];
  const exit = stage.exit;
  const gate = stage.gate;
  const rework = stage.rework;
  const last = position === stages.length - 1;
  const specification = position === 0 ? lockOf(demands, 'SPECIFICATION', null) : null;
  return (
    <div className={ui.form}>
      <label className={ui.field}>
        ID
        <input
          value={stage.id ?? ''}
          autoComplete="off"
          onChange={(event) => {
            onChange({ ...stage, id: event.target.value === '' ? null : event.target.value });
          }}
        />
      </label>
      <label className={ui.field}>
        Agent
        <select
          value={stage.agent ?? ''}
          onChange={(event) => {
            onChange({ ...stage, agent: event.target.value === '' ? null : event.target.value });
          }}
        >
          <option value="">Choose an agent</option>
          {choices.agents.map((agent) => (
            <option key={agent.role} value={agent.role}>
              {agent.role}
              {agent.keepsChanges ? ' (changes the code)' : ' (only judges)'}
            </option>
          ))}
        </select>
      </label>

      <fieldset className={projects.group}>
        <legend>Rework</legend>
        <label className={projects.choice}>
          <input
            type="checkbox"
            checked={rework !== null}
            onChange={(event) => {
              onChange({ ...stage, rework: event.target.checked ? { stage: earlier[0] ?? null, maxRounds: 3 } : null });
            }}
          />
          Defects return to an earlier stage
        </label>
        {rework !== null && (
          <>
            <label className={ui.field}>
              Returns to
              <select
                value={rework.stage ?? ''}
                onChange={(event) => {
                  onChange({
                    ...stage,
                    rework: { ...rework, stage: event.target.value === '' ? null : event.target.value },
                  });
                }}
              >
                <option value="">Choose a stage</option>
                {earlier.map((id) => (
                  <option key={id} value={id}>
                    {id}
                  </option>
                ))}
              </select>
            </label>
            <label className={ui.field} htmlFor={number}>
              Most rounds
              <input
                id={number}
                type="number"
                min={1}
                max={10}
                value={rework.maxRounds}
                onChange={(event) => {
                  onChange({ ...stage, rework: { ...rework, maxRounds: Number(event.target.value) } });
                }}
              />
            </label>
          </>
        )}
      </fieldset>

      <fieldset className={projects.group}>
        <legend>Exit criteria</legend>
        <label className={projects.choice}>
          <input
            type="checkbox"
            checked={exit !== null}
            onChange={(event) => {
              onChange({
                ...stage,
                exit: event.target.checked ? { checks: [], failOn: 'high', minCoverage: null } : null,
              });
            }}
          />
          The stage is verified before the work goes on
        </label>
        {exit !== null && (
          <>
            {choices.checks.map((check) => {
              const lock = lockOf(demands, 'CHECK', check);
              const checked = exit.checks.includes(check);
              // The only stage with a demanded check keeps it: another one can get it first.
              const only = stages.filter((one) => one.exit?.checks.includes(check)).length === 1;
              return (
                <div key={check} className={ui.stack}>
                  <label className={projects.choice}>
                    <input
                      type="checkbox"
                      checked={checked}
                      disabled={checked && lock !== null && only}
                      onChange={(event) => {
                        const others = exit.checks.filter((one) => one !== check);
                        onChange({
                          ...stage,
                          exit: { ...exit, checks: event.target.checked ? [...others, check].sort() : others },
                        });
                      }}
                    />
                    {check}
                  </label>
                  {lock !== null && <Lock>{lock}</Lock>}
                </div>
              );
            })}
            <label className={ui.field}>
              Lowest severity that stops the work
              <select
                value={exit.failOn ?? ''}
                onChange={(event) => {
                  onChange({ ...stage, exit: { ...exit, failOn: event.target.value || null } });
                }}
              >
                {choices.severities.map((severity) => (
                  <option key={severity} value={severity}>
                    {severity}
                  </option>
                ))}
              </select>
            </label>
            <label className={ui.field}>
              Least coverage of the changed files, in percent
              <input
                type="number"
                min={0}
                max={100}
                value={exit.minCoverage ?? ''}
                onChange={(event) => {
                  onChange({
                    ...stage,
                    exit: { ...exit, minCoverage: event.target.value === '' ? null : Number(event.target.value) },
                  });
                }}
              />
            </label>
          </>
        )}
      </fieldset>

      <fieldset className={projects.group}>
        <legend>Gate</legend>
        <label className={projects.choice}>
          <input
            type="checkbox"
            checked={gate !== null}
            disabled={gate !== null && specification !== null}
            onChange={(event) => {
              onChange({
                ...stage,
                gate: event.target.checked ? { returnTo: stage.id, approvers: {}, signature: false } : null,
              });
            }}
          />
          People decide after this stage
        </label>
        {specification !== null && <Lock>{specification}</Lock>}
        {last && demands.some((demand) => demand.kind === 'APPROVAL') && (
          <div className={ui.stack}>
            {demands
              .filter((demand) => demand.kind === 'APPROVAL')
              .map((demand) => (
                <Lock key={demand.item ?? ''}>
                  {`${demand.item ?? ''} approves ${demand.tier === null ? '' : `${tiers(demand.tier)} `}after the last stage whatever the draft says, demanded by ${demand.sources.join(' and ')}.`}
                </Lock>
              ))}
          </div>
        )}
        {gate !== null && (
          <>
            <label className={ui.field}>
              Requested changes return to
              <select
                value={gate.returnTo ?? ''}
                onChange={(event) => {
                  onChange({ ...stage, gate: { ...gate, returnTo: event.target.value || null } });
                }}
              >
                <option value="">Choose a stage</option>
                {upTo.map((id) => (
                  <option key={id} value={id}>
                    {id}
                  </option>
                ))}
              </select>
            </label>
            {[...(position === 0 ? ['requester'] : []), ...choices.approverRoles].map((role) => (
              <label key={role} className={ui.field}>
                {role === 'requester' ? 'requester, who decides about the specification' : role}
                <select
                  value={gate.approvers[role] ?? ''}
                  onChange={(event) => {
                    const approvers = Object.fromEntries(
                      Object.entries(gate.approvers).filter(([one]) => one !== role),
                    );
                    if (event.target.value !== '') {
                      approvers[role] = Number(event.target.value);
                    }
                    onChange({ ...stage, gate: { ...gate, approvers } });
                  }}
                >
                  <option value="">Not asked</option>
                  {[0, 1, 2, 3].map((tier) => (
                    <option key={tier} value={tier}>
                      {tiers(tier)}
                    </option>
                  ))}
                </select>
              </label>
            ))}
            <label className={projects.choice}>
              <input
                type="checkbox"
                checked={gate.signature}
                onChange={(event) => {
                  onChange({ ...stage, gate: { ...gate, signature: event.target.checked } });
                }}
              />
              Approvals are signed with the password
            </label>
          </>
        )}
      </fieldset>

      {(stage.maxParallel !== null || choices.agents.some((agent) => agent.plans)) && (
        <label className={ui.field}>
          Tasks of the plan that run at once
          <input
            type="number"
            min={1}
            max={8}
            value={stage.maxParallel ?? ''}
            onChange={(event) => {
              onChange({ ...stage, maxParallel: event.target.value === '' ? null : Number(event.target.value) });
            }}
          />
        </label>
      )}
    </div>
  );
}
