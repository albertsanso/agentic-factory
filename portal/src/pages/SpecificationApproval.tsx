import { useQuery } from '@tanstack/react-query';
import { queries } from '../api/queries';
import type { Gate, GateDecision, Specification, WorkItem } from '../api/types';
import { Card } from '../components/Card';
import { Problem } from '../components/Problem';
import { ComparedCriteria, SpecificationText } from '../components/specification';
import ui from '../components/ui.module.css';
import { Words } from '../components/Untrusted';
import { Moment } from '../components/values';
import { Decide } from './Decide';
import { Decisions, RiskReasons } from './Gates';

/**
 * The version that the gate is about. Two versions can have the same text, and so the same digest: then it is the last
 * one that was written before the gate opened.
 */
export function versionOf(gate: Gate, versions: Specification[]): Specification | undefined {
  const same = versions.filter((version) => version.change === gate.change);
  return same.findLast((version) => Date.parse(version.createdAt) <= Date.parse(gate.openedAt)) ?? same.at(-1);
}

/** What was asked to change last, before this gate opened. */
function earlierComment(gate: Gate, gates: Gate[]): GateDecision | undefined {
  return gates
    .filter((other) => other.subject === 'SPECIFICATION' && other.id !== gate.id)
    .filter((other) => Date.parse(other.openedAt) < Date.parse(gate.openedAt))
    .flatMap((other) => other.decisions)
    .filter((decision) => decision.comment !== null)
    .sort((one, other) => Date.parse(one.decidedAt) - Date.parse(other.decidedAt))
    .at(-1);
}

/** What the requester decides on before any code is written. There is no change, and nothing was found yet. */
export function SpecificationApproval({ gate, workItem }: { gate: Gate; workItem: WorkItem | undefined }) {
  const versions = useQuery(queries.specifications(gate.workItemId));
  const gates = useQuery(queries.gates(gate.workItemId));
  const shown = versions.data === undefined ? undefined : versionOf(gate, versions.data);
  const before = versions.data?.find((version) => shown !== undefined && version.version === shown.version - 1);
  const comment = gates.data === undefined ? undefined : earlierComment(gate, gates.data);

  return (
    <>
      <div className={ui.columns}>
        {workItem !== undefined && (
          <div className={ui.side}>
            <Card title="What was asked for">
              <Words text={workItem.description} />
              <p className={ui.muted}>By {workItem.requester}</p>
            </Card>
            {before !== undefined && comment !== undefined && (
              <Card title="What was to change">
                <Words text={comment.comment ?? ''} />
                <p className={ui.muted}>
                  By {comment.approver}, <Moment at={comment.decidedAt} />, about an earlier version
                </p>
              </Card>
            )}
          </div>
        )}
        <div className={ui.main}>
          <Card title={shown === undefined ? 'Specification' : `Specification, version ${String(shown.version)}`}>
            <div className={ui.stack}>
              {versions.data === undefined && versions.error === null && <p role="status">Loading the specification…</p>}
              {versions.data === undefined && versions.error !== null && (
                <Problem
                  error={versions.error}
                  doing="The specification cannot be loaded, so there is nothing to decide yet."
                />
              )}
              {versions.data !== undefined && shown === undefined && (
                <p role="alert" className={ui.problem}>
                  The specification that was loaded is not the one that this approval is about, so it is not shown and
                  there is nothing to decide here.
                </p>
              )}
              {shown !== undefined && (
                <SpecificationText
                  specification={shown}
                  criteria={<ComparedCriteria now={shown.criteria} before={before?.criteria ?? null} />}
                />
              )}
            </div>
          </Card>
        </div>
      </div>
      {gate.reasons.length > 0 && (
        <Card title={`Why tier ${String(gate.tier)}`}>
          <RiskReasons reasons={gate.reasons} />
        </Card>
      )}
      <Card title="Decisions">
        <Decisions gate={gate} />
      </Card>
      <Decide gate={gate} shown={shown?.change ?? null} />
    </>
  );
}
