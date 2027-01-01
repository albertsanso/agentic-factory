import { useQuery, type UseQueryResult } from '@tanstack/react-query';
import { useMemo, useState } from 'react';
import { Link, useParams } from 'react-router';
import { ApiProblem } from '../api/client';
import { queries } from '../api/queries';
import type {
  Budget,
  Clarification,
  Diagnosis,
  ImplementedRequirement,
  PullRequest,
  Report,
  Review,
  Run,
  Specification,
  Stage,
  Task,
  Usage,
  Verification,
  WorkItem,
  WorkItemRelease,
} from '../api/types';
import { Card, Loaded } from '../components/Card';
import { PreviewPanel } from '../components/Preview';
import { Problem } from '../components/Problem';
import { projectName } from '../components/project';
import { ComparedCriteria, CoveredCriteria, SpecificationText } from '../components/specification';
import { Chip, describe, Missing, Status, Tier } from '../components/Status';
import { firstLine, reveal } from '../components/text';
import ui from '../components/ui.module.css';
import { OutsideLink, Untrusted, Words } from '../components/Untrusted';
import { Moment, Money, plural, usd } from '../components/values';
import { Changes, DownloadChange, onePath, readChange } from '../diff/Changes';
import { PageHeader } from '../shell/Page';
import { mayAct, readsCampaigns, readsRuns, useSession } from '../shell/session';
import { RunId } from './RunId';
import { Actions, Blocked, useAction } from './Actions';
import { Gates, RiskReasons } from './Gates';
import { isOutdated, latestOfEachStage, Reports, ReviewFindings, Verifications } from './Results';
import { Tasks } from './Tasks';
import styles from './WorkItem.module.css';

export function WorkItemPage() {
  const id = useParams().id ?? '';
  const workItem = useQuery(queries.workItem(id));
  if (workItem.data !== undefined) {
    // Keyed, so that nothing that was typed or opened goes over to another work item.
    return <Details key={id} workItem={workItem.data} />;
  }
  const unknown = workItem.error instanceof ApiProblem && [400, 404].includes(workItem.error.status);
  return (
    <>
      <PageHeader title={unknown ? 'There is no such work item' : 'Work item'} />
      {unknown ? (
        <p>
          Go to the <Link to="/work-items">work items</Link>.
        </p>
      ) : workItem.error === null ? (
        <p role="status">Loading…</p>
      ) : (
        <Problem error={workItem.error} />
      )}
    </>
  );
}

/** The campaign that the work is part of: its title, and a way to it only for who may read campaigns. */
function PartOfCampaign({ campaign }: { campaign: { id: string; title: string } }) {
  const links = readsCampaigns(useSession());
  return (
    <p>
      Part of the campaign{' '}
      {links ? (
        <Link to={`/campaigns/${campaign.id}`}>
          <Untrusted text={campaign.title} />
        </Link>
      ) : (
        <Untrusted text={campaign.title} />
      )}
      .
    </p>
  );
}

/** The requirement that the work comes from, with what it answers for. */
function Implements({ project, of }: { project: string; of: ImplementedRequirement }) {
  return (
    <p>
      Implements {of.criteria.join(', ')} of{' '}
      <Link to={`/projects/${project}/requirements/${String(of.number)}`}>requirement {of.number}</Link>, version{' '}
      {of.version}
      {of.iteration !== null && <>, in iteration {of.iteration}</>}.
    </p>
  );
}

function Details({ workItem }: { workItem: WorkItem }) {
  const allowed = mayAct(useSession());
  const action = useAction(workItem);
  const usage = useQuery(queries.usage(workItem.id));
  const budget = useQuery(queries.budget(workItem.id));
  const reports = useQuery(queries.reports(workItem.id));
  const verifications = useQuery(queries.verifications(workItem.id));
  const gates = useQuery(queries.gates(workItem.id));
  const risk = useQuery(queries.risk(workItem.id));
  const release = useQuery(queries.workItemRelease(workItem.id));
  const isReview = workItem.kind === 'REVIEW';
  const isDiagnosis = workItem.kind === 'DIAGNOSIS';
  // Neither changes anything.
  const changes = !isReview && !isDiagnosis;
  const pullRequest = useQuery({ ...queries.pullRequest(workItem.id), enabled: changes });
  const diagnosis = useQuery({ ...queries.diagnosis(workItem.id), enabled: isDiagnosis });
  const review = useQuery({ ...queries.review(workItem.id), enabled: isReview });
  const title = firstLine(workItem.description);
  const blocked = workItem.status === 'BLOCKED';
  const specifications = useQuery(queries.specifications(workItem.id));
  const planned = workItem.stages.some(({ runsTasks }) => runsTasks);
  const tasks = useQuery({ ...queries.tasks(workItem.id), enabled: planned });
  const change = latestChange(usage.data, workItem.stages, tasks.data);

  return (
    <>
      <PageHeader
        title={reveal(title)}
        name={<Untrusted text={title} />}
        above={
          <>
            <Link to="/work-items">Work items</Link> / {projectName(workItem.project)} /{' '}
            {workItem.repository} /{' '}
            <span className={ui.code}>{workItem.id}</span>
          </>
        }
        below={
          <div className={ui.chips}>
            <Status kind="workItem" value={workItem.status} />
            <Status kind="kind" value={workItem.kind} />
            {risk.data !== undefined && <Tier tier={risk.data?.tier} />}
            <Chip>{workItem.workflow}</Chip>
          </div>
        }
      >
        <Actions workItem={workItem} allowed={allowed} action={action} />
      </PageHeader>
      <Problem error={action.problem} />
      {blocked && (
        <Blocked
          workItem={workItem}
          allowed={allowed}
          action={action}
          budget={budget.data}
          verifications={verifications.data ?? []}
        />
      )}
      <Stages stages={workItem.stages} rounds={workItem.reworkRounds} status={workItem.status} />
      {workItem.status === 'CANCELLED' && workItem.blockedReason !== null && (
        <p className={ui.notice}>
          <Untrusted text={workItem.blockedReason} />
        </p>
      )}
      <div className={ui.columns}>
        <div className={ui.main}>
          <Card title="What was asked for">
            <Words text={workItem.description} />
            <p className={ui.muted}>
              By {workItem.requester}, <Moment at={workItem.receivedAt} />
            </p>
            {workItem.issue !== null && (
              <p>
                From <OutsideLink url={workItem.issue.url}>issue #{workItem.issue.number}</OutsideLink>
              </p>
            )}
            {workItem.urgentReason !== null && (
              <p>
                Outside an iteration, because: <Untrusted text={workItem.urgentReason} />
              </p>
            )}
            {workItem.requirement !== null && <Implements project={workItem.project} of={workItem.requirement} />}
            {workItem.campaign !== null && <PartOfCampaign campaign={workItem.campaign} />}
          </Card>
          <TheSpecification query={specifications} stages={workItem.stages} reports={reports.data ?? []} />
          {planned && <Tasks query={tasks} blocked={blocked} usage={usage.data} />}
          {workItem.clarifications.length > 0 && <Clarifications clarifications={workItem.clarifications} />}
          <Card title="Runs">
            <Loaded query={usage}>{(data) => <Runs usage={data} />}</Loaded>
          </Card>
          {isReview && (
            <Card title="Findings of the review">
              <Loaded query={review}>
                {(data) => (data === null ? <Missing why="No review yet." /> : <ReviewFindings review={data} />)}
              </Loaded>
            </Card>
          )}
          {isDiagnosis && (
            <Card title="Diagnosis">
              <Loaded query={diagnosis}>
                {(data) => (data === null ? <Missing why="No diagnosis yet." /> : <TheDiagnosis diagnosis={data} />)}
              </Loaded>
            </Card>
          )}
          <Card title="Reports of the agents">
            <Loaded query={reports}>{(data) => <Reports reports={data} stages={workItem.stages} />}</Loaded>
          </Card>
          <Card title="Checks of the factory">
            <Loaded query={verifications}>{(data) => <Verifications verifications={data} stages={workItem.stages} />}</Loaded>
          </Card>
          {changes && (
            <Card title="Change">
              {change === null ? (
                <Missing why="There is no change yet." />
              ) : (
                <TheChange workItemId={workItem.id} about={change} />
              )}
            </Card>
          )}
        </div>
        <div className={ui.side}>
          {changes && <PreviewPanel workItemId={workItem.id} />}
          <Card title="Approvals">
            <Loaded query={gates}>{(data) => <Gates gates={data} />}</Loaded>
          </Card>
          <Card title="From the intent to the result">
            {isDiagnosis ? (
              <Loaded query={diagnosis}>{(data) => <DiagnosisChain workItem={workItem} diagnosis={data} />}</Loaded>
            ) : isReview ? (
              <Loaded query={review}>{(data) => <ReviewChain workItem={workItem} review={data} />}</Loaded>
            ) : (
              <Loaded query={pullRequest}>
                {(data) => (
                  <Chain
                    workItem={workItem}
                    pullRequest={data}
                    hasChange={change !== null}
                    verifications={verifications.data ?? []}
                  />
                )}
              </Loaded>
            )}
          </Card>
          <TheRelease release={release.data} status={workItem.status} />
          <Card title="Budget">
            <Loaded query={budget}>{(data) => <BudgetBar budget={data} />}</Loaded>
          </Card>
          <Card title="Risk">
            <Loaded query={risk}>
              {(data) =>
                data === null ? (
                  <Missing why="Not assessed yet: that needs a change." />
                ) : (
                  <div className={ui.stack}>
                    <div>
                      <Tier tier={data.tier} />
                    </div>
                    <RiskReasons reasons={data.reasons} />
                  </div>
                )
              }
            </Loaded>
          </Card>
        </div>
      </div>
    </>
  );
}

/** Nothing for a project without releases, and for work that is neither merged nor in one. */
function TheRelease({ release, status }: { release: WorkItemRelease | undefined; status: string }) {
  if (release === undefined || !release.releasing || (release.number === null && status !== 'DONE')) {
    return null;
  }
  return (
    <Card title="Release">
      {release.number === null ? (
        <p>This work is merged and in no release yet.</p>
      ) : (
        <div className={ui.stack}>
          <p>
            In release{' '}
            <Link to={`/projects/${release.project}/releases/${String(release.number)}`}>
              <Untrusted text={release.version ?? ''} />
            </Link>
          </p>
          <div>
            <Status kind="release" value={release.status ?? ''} />
          </div>
          {release.deployments.length === 0 ? (
            <p className={ui.muted}>No deployment of it is known.</p>
          ) : (
            <ul className={ui.list}>
              {release.deployments.map((one) => (
                <li key={`${one.environment} ${one.at}`}>
                  Deployed to <Untrusted text={one.environment} />, <Moment at={one.at} />
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </Card>
  );
}

/** The built-in approver of a specification: whoever submitted the work. */
const REQUESTER = 'requester';

const STAGE_WORDS: Record<string, string> = { DONE: 'done', CURRENT: 'current', UPCOMING: 'upcoming' };

function Stages({ stages, rounds, status }: { stages: Stage[]; rounds: number; status: string }) {
  if (stages.length === 0) {
    return <Missing why="The stages are not known: the version of the workflow is missing." />;
  }
  return (
    <section aria-label="Stages" className={styles.stages}>
      <ol>
        {stages.map((stage) => (
          <li
            key={stage.stage}
            className={styles[stage.state.toLowerCase()]}
            aria-current={stage.state === 'CURRENT' ? 'step' : undefined}
          >
            <span aria-hidden="true" className={styles.dot} />
            <span>
              {stage.stage}{' '}
              <span className={styles.state}>
                {STAGE_WORDS[stage.state] ?? stage.state}
                {stage.state === 'CURRENT' && `, ${describe('workItem', status).words.toLowerCase()}`}
              </span>
              {stage.approvers.length > 0 && (
                <span className={styles.gate}>
                  then approval by{' '}
                  {stage.approvers
                    .map(({ role, fromTier }) =>
                      role === REQUESTER ? 'the requester' : `${role} from tier ${String(fromTier)}`,
                    )
                    .join(', ')}
                </span>
              )}
            </span>
          </li>
        ))}
      </ol>
      {rounds > 0 && (
        <p className={ui.muted}>
          Sent back {plural(rounds, 'time')} for rework since the start or since a person last stepped in.
        </p>
      )}
    </section>
  );
}

const SAID: Record<string, string> = {
  ANSWER: 'Answer',
  REQUESTED_CHANGE: 'Changes requested at the approval',
  REVIEW: 'Changes requested on the pull request',
  CHECKS: 'Failed checks of the pull request',
  CONFLICT: 'Conflicts with the base branch',
};

function Clarifications({ clarifications }: { clarifications: Clarification[] }) {
  return (
    <Card title="Questions and answers">
      <ul className={ui.list}>
        {clarifications.map((clarification, index) => (
          <li key={index} className={ui.stack}>
            <div className={ui.muted}>At the stage {clarification.stage}</div>
            {clarification.question !== '' && <Words text={clarification.question} />}
            <strong>{SAID[clarification.kind] ?? clarification.kind}</strong>
            <Words text={clarification.answer} />
          </li>
        ))}
      </ul>
    </Card>
  );
}

function Runs({ usage }: { usage: Usage }) {
  const links = readsRuns(useSession());
  if (usage.runs.length === 0) {
    return <Missing why="No agent has started yet." />;
  }
  return (
    <>
      <ul className={ui.list}>
        {usage.runs.map((run) => (
          <li key={run.runId} className={ui.row}>
            <span>
              <strong>{run.stage}</strong>{' '}
              <span className={ui.muted}>
                {run.task !== null && `task ${run.task} · `}
                {run.agentRole} {run.agentVersion}
                {run.attempts > 1 && ` · ${plural(run.attempts, 'attempt')}`}
              </span>
              <br />
              <RunId id={run.runId} link={links} />
            </span>
            <span className={ui.chips}>
              <Status kind="run" value={run.status} />
              <Money cost={costOf(run)} none="No model call yet" />
            </span>
          </li>
        ))}
      </ul>
      <p className={ui.muted}>
        In all <Money cost={costOf(usage.total)} none="no model call yet" />
      </p>
    </>
  );
}

function costOf(figures: Pick<Run, 'calls' | 'costUsd' | 'costComplete'>) {
  return figures.calls === 0 ? null : { usd: figures.costUsd, complete: figures.costComplete };
}

function BudgetBar({ budget }: { budget: Budget }) {
  return (
    <div className={ui.stack}>
      <div className={ui.row}>
        <span>Spent</span>
        <strong>
          <Money cost={{ usd: budget.costUsd, complete: budget.costComplete }} none="" /> of{' '}
          {usd(budget.workItemBudgetUsd)}
        </strong>
      </div>
      <progress
        className={styles.bar}
        aria-label="Spent part of the budget"
        max={budget.workItemBudgetUsd}
        value={Math.min(budget.costUsd, budget.workItemBudgetUsd)}
      />
      <span className={ui.muted}>Each run may cost up to {usd(budget.runBudgetUsd)}.</span>
    </div>
  );
}

/**
 * The last run that left a change, which names it: the change is loaded again only when there is another one. A stage
 * whose requester approves what it wrote leaves a specification and no change, and the one before the tasks a plan. A run
 * of a task changes nothing until it is merged, so while tasks run the number of the merged ones names the change.
 */
function latestChange(usage: Usage | undefined, stages: Stage[], tasks: Task[] | undefined): string | null {
  const without = stages
    .filter(
      ({ approvers }, index) =>
        approvers.some(({ role }) => role === REQUESTER) || stages[index + 1]?.runsTasks === true,
    )
    .map(({ stage }) => stage);
  const run = usage?.runs
    .filter(({ status, task }) => task === null && ['SUCCEEDED', 'DEFECTS_FOUND'].includes(status))
    .filter(({ stage }) => !without.includes(stage))
    .at(-1);
  const merged = tasks?.filter(({ state }) => state === 'DONE').length ?? 0;
  return run?.runId ?? (merged > 0 ? `tasks-${String(merged)}` : null);
}

/** Nothing for work without one, such as that of a workflow without the stage. */
function TheSpecification({
  query,
  stages,
  reports,
}: {
  query: UseQueryResult<Specification[]>;
  stages: Stage[];
  reports: Report[];
}) {
  const latest = query.data?.at(-1);
  if (latest === undefined) {
    return query.data === undefined && query.error !== null ? (
      <Card title="Specification">
        <Problem error={query.error} />
      </Card>
    ) : null;
  }
  const { approvedBy, approvedAt, coverage } = latest;
  const tested = reports.find((report) => report.role === coverage?.agentRole);
  return (
    <Card title="Specification">
      <div className={ui.stack}>
        <div className={ui.chips}>
          <Chip>Version {latest.version}</Chip>
          {latest.runId === null && <Chip>The brief of its campaign</Chip>}
          {approvedBy !== null && approvedAt !== null ? (
            <>
              <Status kind="gate" value="APPROVED" />
              <span className={ui.muted}>
                by {approvedBy}, <Moment at={approvedAt} />
              </span>
            </>
          ) : (
            <Missing why="Not approved" />
          )}
        </div>
        <SpecificationText
          specification={latest}
          criteria={
            <>
              {coverage !== null && (
                <p className={ui.muted}>
                  Which tests cover a criterion is what the agent “{coverage.agentRole}” says.
                  {tested !== undefined && isOutdated(stages, tested.stage) && ' It is from an earlier round.'}
                </p>
              )}
              {approvedBy === null ? (
                <ComparedCriteria now={latest.criteria} before={null} />
              ) : (
                <CoveredCriteria criteria={latest.criteria} coverage={coverage} />
              )}
            </>
          }
        />
      </div>
    </Card>
  );
}

function TheChange({ workItemId, about }: { workItemId: string; about: string }) {
  const [shown, setShown] = useState(false);
  const change = useQuery(queries.change(workItemId, shown ? about : null));
  const read = useMemo(() => (change.data === undefined ? null : readChange(change.data)), [change.data]);
  return (
    <div className={ui.stack}>
      <div className={ui.actions}>
        {!shown && (
          <button
            type="button"
            className={ui.button}
            onClick={() => {
              setShown(true);
            }}
          >
            Show the change
          </button>
        )}
        <DownloadChange workItemId={workItemId} />
      </div>
      {shown && change.data === undefined && change.error === null && <p role="status">Loading…</p>}
      <Problem error={change.data === undefined ? change.error : null} />
      {read?.problem != null && <p role="alert">The change cannot be shown. {read.problem} Download it instead.</p>}
      {read?.files != null && <Changes key={about} files={read.files} />}
    </div>
  );
}

function Step({ children, outstanding = false }: { children: React.ReactNode; outstanding?: boolean }) {
  return <li className={outstanding ? styles.outstanding : undefined}>{children}</li>;
}

function Chain({
  workItem,
  pullRequest,
  hasChange,
  verifications,
}: {
  workItem: WorkItem;
  pullRequest: PullRequest | null;
  hasChange: boolean;
  verifications: Verification[];
}) {
  const latest = latestOfEachStage(verifications).filter(({ stage }) => !isOutdated(workItem.stages, stage));
  const passed = latest.filter((verification) => verification.status === 'PASSED').length;
  return (
    <ol className={styles.chain}>
      <Step>
        <strong>Intent</strong> of {workItem.requester}
      </Step>
      {hasChange ? (
        <Step>
          <strong>Change</strong> · <DownloadChange workItemId={workItem.id} />
        </Step>
      ) : (
        <Step outstanding={workItem.status !== 'DONE' && workItem.status !== 'CANCELLED'}>
          <Missing why="No change yet" />
        </Step>
      )}
      {hasChange && (
        <Step>
          <strong>Checks</strong> ·{' '}
          {latest.length === 0 ? (
            <Missing why="nothing was checked" />
          ) : (
            `${String(passed)} of ${plural(latest.length, 'checked stage')} passed`
          )}
        </Step>
      )}
      {pullRequest !== null && (
        <PullRequestLinks
          workItem={workItem.id}
          pullRequest={pullRequest}
          ended={workItem.status === 'CANCELLED'}
        />
      )}
    </ol>
  );
}

function PullRequestLinks({
  workItem,
  pullRequest,
  ended,
}: {
  workItem: string;
  pullRequest: PullRequest;
  ended: boolean;
}) {
  const merged = pullRequest.status === 'MERGED';
  return (
    <>
      <Step>
        {pullRequest.url !== null && pullRequest.number !== null ? (
          <OutsideLink url={pullRequest.url}>Pull request #{pullRequest.number}</OutsideLink>
        ) : (
          <strong>Pull request</strong>
        )}{' '}
        <Status kind="pullRequest" value={pullRequest.status} />
        {pullRequest.reason !== null && (
          <div>
            <Untrusted text={pullRequest.reason} />
          </div>
        )}
      </Step>
      {merged && (
        <Step>
          <strong>
            {pullRequest.automaticMerge.state === 'MERGED' ? 'Merged by the factory' : 'Merged by a person'}
          </strong>
          {pullRequest.mergeCommit !== null && (
            <>
              {' '}
              as <span className={ui.code}>{pullRequest.mergeCommit}</span>
            </>
          )}
          {pullRequest.automaticMerge.state === 'MERGED' && (
            <MergedByTheFactory workItem={workItem} grounds={pullRequest.automaticMerge.grounds} />
          )}
        </Step>
      )}
      {!merged && !ended && !['CLOSED', 'EMPTY', 'WITHDRAWN'].includes(pullRequest.status) && (
        <Step outstanding>
          <Outlook merge={pullRequest.automaticMerge} />
        </Step>
      )}
    </>
  );
}

/** Whether the factory will merge the open pull request, what it waits for, or why a person has to. */
function Outlook({ merge }: { merge: PullRequest['automaticMerge'] }) {
  if (merge.state !== 'WAITING' && merge.state !== 'HELD') {
    return <>Merge outstanding: people merge it, not the factory</>;
  }
  return (
    <>
      {merge.state === 'WAITING'
        ? 'Merge outstanding: the factory merges it once what it waits for has passed'
        : 'Merge outstanding: a person has to merge it'}
      <ul>
        {merge.reasons.map((reason) => (
          <li key={`${reason.code} ${reason.detail}`}>
            <Untrusted text={reason.detail} />
          </li>
        ))}
      </ul>
    </>
  );
}

function MergedByTheFactory({
  workItem,
  grounds,
}: {
  workItem: string;
  grounds: PullRequest['automaticMerge']['grounds'];
}) {
  const sample = useQuery(queries.mergeSample(workItem));
  return (
    <div>
      {grounds !== null && (
        <div>
          Tier {grounds.tier} by the policy {grounds.policyVersion}
          {grounds.checks.length > 0 && (
            <>
              , with the checks <Untrusted text={grounds.checks.join(', ')} /> passed
            </>
          )}
          .
        </div>
      )}
      {sample.data != null && sample.data.state !== 'NOT_DRAWN' && (
        <div>
          <Link to={`/work-items/${workItem}/merge-sample`}>
            {sample.data.state === 'WAITING'
              ? 'Waits for its review'
              : sample.data.state === 'PASSED'
                ? 'Reviewed: no defect'
                : 'Reviewed: a defect'}
          </Link>
        </div>
      )}
    </div>
  );
}

const CAUSES: Record<string, string> = {
  code: 'A defect in the code',
  test: 'A defect in a test',
  dependency: 'A dependency',
  configuration: 'The configuration of the build',
  infrastructure: 'The infrastructure',
  unknown: 'Not found',
};

function TheDiagnosis({ diagnosis }: { diagnosis: Diagnosis }) {
  const found = diagnosis.diagnosis;
  return (
    <div className={ui.stack}>
      <p>
        Commit <span className={ui.code}>{diagnosis.commit}</span>.{' '}
        {diagnosis.repeated ? 'It failed again when it was run again.' : 'It was not run again.'}
      </p>
      <h3>Failed checks</h3>
      <ul>
        {diagnosis.checks.map((check) => (
          <li key={check.name}>
            {check.url === null ? <Untrusted text={check.name} /> : <OutsideLink url={check.url}>{check.name}</OutsideLink>}
          </li>
        ))}
      </ul>
      {found === null ? (
        <Missing why="No agent has said why." />
      ) : (
        <>
          <p>
            <strong>Cause, as the agent claims:</strong> {CAUSES[found.cause] ?? found.cause}
          </p>
          <Words text={found.explanation} agent="build-analyst" />
          {found.suspectedFlaky && <p>The agent suspects that the failure is flaky. That is only a suspicion.</p>}
          {found.evidence.length > 0 && (
            <>
              <h3>Evidence</h3>
              <ul>
                {found.evidence.map((entry, index) => (
                  <li key={index}>
                    {entry.file !== '' && (
                      <span className={ui.code}>
                        {onePath(entry.file)}
                        {entry.line > 0 && `:${String(entry.line)}`}{' '}
                      </span>
                    )}
                    <Untrusted text={entry.text} />
                  </li>
                ))}
              </ul>
            </>
          )}
          {found.suggestedFix.trim() !== '' && (
            <>
              <h3>Suggested fix</h3>
              <Words text={found.suggestedFix} agent="build-analyst" />
            </>
          )}
        </>
      )}
    </div>
  );
}

function DiagnosisChain({ workItem, diagnosis }: { workItem: WorkItem; diagnosis: Diagnosis | null }) {
  return (
    <ol className={styles.chain}>
      <Step>
        <strong>Request</strong> of {workItem.requester}
      </Step>
      {workItem.pullRequest !== null && (
        <Step>
          <OutsideLink url={workItem.pullRequest.url}>Pull request #{workItem.pullRequest.number}</OutsideLink>
        </Step>
      )}
      {diagnosis !== null &&
        (diagnosis.comment !== null ? (
          <Step>
            <OutsideLink url={diagnosis.comment}>Comment</OutsideLink> <Status kind="diagnosis" value={diagnosis.state} />
          </Step>
        ) : (
          <Step outstanding={workItem.status !== 'CANCELLED'}>
            Comment <Status kind="diagnosis" value={diagnosis.state} />
            {diagnosis.reason !== null && (
              <div>
                <Untrusted text={diagnosis.reason} />
              </div>
            )}
          </Step>
        ))}
    </ol>
  );
}

function ReviewChain({ workItem, review }: { workItem: WorkItem; review: Review | null }) {
  return (
    <ol className={styles.chain}>
      <Step>
        <strong>Request</strong> of {workItem.requester}
      </Step>
      {workItem.pullRequest !== null && (
        <Step>
          <OutsideLink url={workItem.pullRequest.url}>Pull request #{workItem.pullRequest.number}</OutsideLink>
          {review?.commit != null && (
            <>
              {' '}
              at <span className={ui.code}>{review.commit}</span>
            </>
          )}
        </Step>
      )}
      {review !== null &&
        (review.reviewUrl !== null ? (
          <Step>
            <OutsideLink url={review.reviewUrl}>Review</OutsideLink> <Status kind="review" value={review.status} />
          </Step>
        ) : (
          <Step outstanding={workItem.status !== 'CANCELLED'}>
            Review <Status kind="review" value={review.status} />
            {review.reason !== null && (
              <div>
                <Untrusted text={review.reason} />
              </div>
            )}
          </Step>
        ))}
    </ol>
  );
}
