# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- A `Deployment` belongs to a release (`project`, `number`) and stores no commit. Repositories of projects without releases have none, and the platform is asked only for a repository with a tagged release.
- `ReleaseContents` already tells, from the first parents of a comparison of two commits, which work items lie between them.
- Nothing reads telemetry. Agents reach other systems only through external MCP tools that read, approved by digest.
- A build diagnosis has the whole path that an analysis needs: a work item that the factory requests, a preparation outside any workflow, a stage whose changes are discarded, and a result that change delivery publishes once (`BuildDiagnosis`, `DiagnosisPosting`).
- Gates have a subject, approver roles, decisions from the portal and Slack, reminders, access checks and journal entries.
- The credential of the App already asks for `actions: write` to run jobs again; starting a workflow needs the same permission.

## Goals / Non-Goals

**Goals:**

- Whether a deployment made things worse is computed by the factory, never claimed by an agent.
- Nothing an agent says chooses what runs on production beyond naming an action that people wrote and approved.
- A repository without the new settings behaves as today.

**Non-Goals:**

- Automatic rollback, faster gates for hotfixes, postmortem drafts, on-call rotas.
- Logs and traces read by the factory itself; agents read them through external tools.
- Finding which service of several in one repository is hit.

## Decisions

### 1. A context `asf-operations`

Deployment checks, incidents, runbooks and actions are a new bounded context with `-api`, `-core`, `-persistence` (schema `operations`), `-rest-api`, `-adapter-api`, `-adapter-prometheus` and `-adapter-github`. It runs in the control plane. Deployments stay in change delivery, which owns releases; operations reads them through `ChangeDeliveryApi`.

*Alternative:* more of change delivery. It already holds pull requests, builds, releases and audit packs, and alerts have nothing to do with delivering a change.

### 2. Deployments without a release

A deployment names repository, commit, environment and time; the release becomes optional. The platform is asked for every repository with `releases.production`, and `POST /deployments` takes a report of a pipeline for any of them, besides the endpoint below a release. Outside releases only production is recorded. A release claims a deployment of its commit at once if the repository has a tagged release, as before, and otherwise once it is signed, as its commit can still change; a release shows the unclaimed ones of its commits meanwhile.

For every deployment to production, the commits since the one before it are compared (`ReleaseContents`) after the event `ProductionDeployed`, and `ChangesDeployed` records the work items, without a version. A release adds the version later. The first deployment that is known has nothing to compare with and holds no work, and neither does an earlier commit deployed again.

A migration fills `commit` of existing rows from the release. `ReleaseDeployed` stays as it is.

### 3. Telemetry

One Prometheus-compatible server (`asf.telemetry.url`, `ASF_TELEMETRY_TOKEN_FILE`), read by the control plane alone, with the queries per repository:

```yaml
releases: { production: production }   # exists
telemetry:
  window: 30m        # compared on each side
  settle: 5m         # left out after the deployment
  signals:
    - name: error-rate
      query: 'sum(rate(http_requests_total{job="shop",code=~"5.."}[5m])) / sum(rate(http_requests_total{job="shop"}[5m]))'
      worse: higher  # or lower
      by: 50%        # relative change that counts
      floor: 0.01    # values below this never count
```

A port `Telemetry` gives the samples of a query over a time. `telemetry` needs `releases.production`, and a wrong entry stops the start.

### 4. A check of a deployment

`DeploymentCheck`, one per production deployment of a repository with `telemetry` that is at most a day old when it is recorded, so that the history read at the first start is not judged. `VerificationSweep` of operations, under a `Lease`, evaluates it once `settle + window` has passed. `Comparison` (pure) takes the median of each signal before and after and answers `PASSED`, `REGRESSED` or `UNKNOWN`: no or too few samples (less than half of the expected), or a server that cannot be asked for an hour past the end, are `UNKNOWN` and never `PASSED`. A later deployment of the repository within the window makes it `SUPERSEDED`. A regression of any signal records `DeploymentRegressed`, which opens an incident.

*Alternative:* an agent that judges graphs. It costs money for every deployment and its answer cannot be repeated.

### 5. Alerts

`POST /alerts` takes the body of an Alertmanager webhook. Its caller is an API user with the new role `monitor`, which can do nothing else. Each alert names the repository in its label `repository`. An alert whose fingerprint has an open incident joins it; `resolved` marks it and closes nothing. At most `asf.incidents.max-open` (5) analyses per repository run; further incidents are recorded without one. Every text of an alert is data, fenced in the task.

### 6. An incident and its analysis

`Incident` (`OPEN`, `ANALYSING`, `REPORTED`, `ACTING`, `CLOSED`) holds alerts or the regressed check, the deployments of the 24 hours before, and the report. Each incident gets a work item requested by `factory`, workflow `incident@1.0.0` with `result: incident` and one stage `analyse` by `sre`, as a diagnosis does: `IncidentPrepared` starts the stage from the deployed commit, and the task holds the alerts, the signals, and the work items and commits of the recent deployments. The agent discards its changes and produces `incident-report@1.0.0`: candidates ranked with their evidence, whether the evidence points to one, affected services, suspect changes, and optionally the ID of one action of the runbooks that the task names.

The shipped agent has `read_file` and `run_command`. An operator publishes a version with the external tools of their telemetry.

### 7. Runbooks

```yaml
# config/runbooks/shop/1.0.0.yaml
runbook: shop
version: 1.0.0
repository: shop
actions:
  - id: rollback
    kind: rollback        # or other
    title: Deploy the previous version
    workflow: deploy.yml  # a workflow_dispatch of the repository
    ref: main
    inputs: { commit: "${previousCommit}" }
```

The control plane publishes the files at startup; a published version never changes. A person with the approver role `security` approves one by its digest, and the highest approved version of each name counts. Inputs are literals or `${previousCommit}` and `${deployedCommit}`, which the factory fills in; nothing an agent or an alert says reaches an input. A report that names an action that no approved runbook has is kept, the action is not offered, and `ActionRefused` is journaled.

After a regression, the action of kind `rollback` is proposed also when the analysis fails or names none.

*Alternative:* HTTP calls to any address. It would put a further kind of credential into the control plane and let a runbook reach anything.

### 8. The approval is a gate

A proposal opens a gate with the new subject `ACTION` for the approver role `on-call`, on the work item of the incident. Its evidence is the report, the runbook version, the action and its filled inputs, and the decision names their digest. Approval records `ActionRequested`, as delivery does. A request for changes returns to `analyse` with the comment. Cancelling the work item rejects the proposal. The requester is `factory`, so nobody is excluded.

*Alternative:* a decision of its own, which would repeat portal, Slack, reminders, access and journal.

### 9. An action runs once

`ActionExecution` is committed as `STARTING` before GitHub is asked. If the answer is lost, it is `UNKNOWN`, people are told, and it is never repeated by itself. Afterwards the signals are compared with those before the incident's deployment: `RECOVERED`, `NOT_RECOVERED` or `UNKNOWN`. A person closes the incident.

### 10. Hotfix

`POST /incidents/{id}/hotfix` submits an ordinary intent, through work management as an issue does, in the name of the caller, with the report fenced. Workflow, tiers and gates are those of any work.

### 11. Escaped defects

Work management keeps `DefectEscape` rows: the delivered work item, who linked it, why, and the incident or bug work item. Operators and those with `on-call` in the project add and withdraw them (`POST` and `DELETE /work-items/{id}/escape`). The figure counts each work item once, in the period in which it was first linked, and `DeliveryFigures` alone decides it. It is compared with the period before, and fewer is better.

## Risks / Trade-offs

- [A regression that is not caused by the deployment] → it only proposes; a person decides.
- [Noisy signals] → `by`, `floor` and the median; the check shows both values.
- [Commits deployed by people's pipelines that never report] → no check; the README says how to report.
- [A rollback workflow that ignores its input] → the recovery check shows it.
- [Alerts flood] → deduplication, the limit of open analyses, and the budgets of work items.

## Migration Plan

Deployments get `commit` (filled from releases) and a nullable release. The other tables are new. Without `telemetry`, runbooks and a `monitor` user nothing changes. The way back is the earlier release: the new tables stay unused, but deployments without a release have to be deleted first, which the README says.

## Open Questions

None.
