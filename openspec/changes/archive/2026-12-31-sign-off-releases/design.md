# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- A work item is `DONE` when people merge its pull request. `ChangeSet` keeps the merge commit, and `ChangeDeliveryApi.findByCommit` leads from a merge commit, or one that the factory pushed, to the work item. With a rebase merge, only the last commit is known.
- People also merge pull requests of their own into the same branch. Nothing records those.
- A gate belongs to a work item and a run. The scope of an iteration is approved without a gate: a `Submission` with a digest, required roles and decisions, each role by another person.
- The Tester's coverage per criterion is read with `StageResults.specifications`. `BuildJudge` judges the build of any commit of a followed repository.
- `ProvenanceComposer` of governance composes the chain of one work item and names missing links. No other context can ask for it.
- People sign in with a name and a password from the users file. A session holds no right; `SignInLimit` slows guessing. API users have a token and may have no password.
- `RunApi.requestProposal` runs an agent without a work item and ends with `ProposalEnded`. Only iterations use it.
- The token of the GitHub App is asked for with a fixed set of permissions. If the installation lacks one of them, it falls back to a token that cannot read checks either.
- Published workflow versions never change, and equality with their file is checked at each start.
- `ProjectSeparation` covers everything below `/projects/{key}/`.

## Goals / Non-Goals

**Goals:**

- What is in a release follows from Git and not from a list that somebody keeps.
- Nothing about a release rests on what an agent says, except the wording of its notes and the Tester's coverage, which is marked as such.
- A project whose workflow says nothing about releases or signatures notices nothing.

**Non-Goals:**

- Holding back a deployment. The factory withholds the tag; a pipeline that deploys without it is only recorded.
- Proving a signature to somebody who does not trust the factory or its database.
- Releases from another branch than the one that pull requests go to.
- Meeting a particular regulation. The template gives evidence; whether it is enough is for the people who use it.

## Decisions

### 1. Releases live in change delivery

`Release` is an aggregate of `asf-change-delivery-core`, in the schema `change_delivery`, as the target structure has it. It needs merges, commits, builds, tags and deployments, which are there. The rest it asks for through `api` modules: `Workflows` and `Projects`, `StageResults`, `VerificationRecords`, `GateRecords`, and two new ones, each one lookup for many work items:

- `ReleaseTraces` in `asf-work-management-api`: requirement with version and title, slice, criteria, iteration with the decisions about its scope, urgent reason and requester.
- `ProvenanceRecords` in `asf-governance-api`: the provenance of a work item as governance composes it.

*Alternative:* work management, next to iterations. It would need the source host and its credentials, which only change delivery has.

### 2. A release is one commit per repository

```
 base branch of one repository

 ... P ----- a ----- b ----- c ----- H ----- d ...
     ^       |       |       |       ^       |
     |       factory person  factory |       merged later: next release
     last signed release             commit of this release
```

A person prepares a release with a version and, if they want, a commit for each repository; without one it is the head of the base branch. The factory lists the commits from the last signed release `P` to `H` with GitHub's comparison and follows the first parents:

| First-parent commit | Counts as |
| --- | --- |
| Merge commit of a change set (`findByCommit`) | Its work item, with all commits behind its other parents |
| Belongs to a pull request of the factory (`GET /commits/{sha}/pulls`), as after a rebase merge | The same work item |
| Belongs to another pull request | An *outside change*, named by that pull request |
| Anything else | An outside change, named by its commit |

- A change set whose merge the factory has not recorded yet holds the release, which says to read it again.
- The first release of a repository needs a commit or tag to start from. There is no sensible guess, and the pack says where the record begins.
- `H` must be on the base branch and descend from `P`. More than 2,000 first-parent commits are refused, never cut.
- Reading takes many calls, so `POST` only stores the draft and records `ReleaseRequested`; `ReadReleaseCommand` runs outside any workflow. A draft can be read again, also at other commits.
- Repositories without `github`, and those with nothing new, are left out and named.

A project has at most one release that is not signed or cancelled. Work merged later has a commit after `H`, so it goes into the next release without a rule.

*Alternative:* people choose the work items. The commit would then hold work that the release does not name.

### 3. States

```
              submit            last signature          all tags exist
  DRAFT ----------------> IN_SIGN_OFF ----------> SIGNED ----------> RELEASED
    ^                          |                     |
    +--------------------------+                     | no tag exists yet
       refused, or taken back                        v
  DRAFT, IN_SIGN_OFF ----------------------------> CANCELLED
```

Deployments are facts next to the state and never change it. The last signed release that was not cancelled is where the next one starts. A version has letters, digits, `.`, `-` and `+`, and is unique among the releases of the project that were not cancelled.

### 4. What holds the sign-off

`ReleaseReadiness`, pure, names each open point:

| Point | Closed by |
| --- | --- |
| A criterion of a work item without a test that the Tester named as passing | A *statement* that says how it was verified |
| An outside change | A statement: the requirement of the project that it serves, or why it is there |
| With `audit-pack`: a work item without a requirement or urgent reason | A statement, likewise |
| A build of `H` that runs or is broken | Passing, or another commit |
| A change set whose merge is not recorded | Reading again |

A build that is flaky counts as passed. A commit without any check does not hold the release, as many repositories have none; it is shown to those who sign.

A statement has an author, a time and a text, and belongs to one release. Whoever made one cannot sign that release, so nobody approves their own evidence.

*Alternatives:* covering the criterion with a later work item, but coverage belongs to the work item that has the criterion; or letting signers override, which leaves no text to judge.

### 5. The sign-off

It reuses the model of a scope: digest, roles, decisions, each role by another person. `Submission` stays in work management, and `Release` gets its own; the two share no code across contexts.

- The digest covers version, commits, work items, outside changes, criteria with their tests, statements, notes, builds, and the hash of the audit pack.
- Roles come from the `release` block of the workflow version that the project has when the release is submitted, which is stored with it. Without a block the project has no releases.
- Whether somebody has a role is asked of `Projects.approverRolesOf` at the moment of the decision. The person who submitted can sign.
- Refusing needs a comment and returns the release to `DRAFT`. Any edit makes earlier decisions void; they stay on record.

*Alternative:* a gate. Its evidence, provenance and separation of duties are about one change of one work item, as decided for scopes.

### 6. What a signature is

A decision that needs one is accepted only with a fresh confirmation by password.

```
 portal                    control plane
   | POST /signatures         |
   |  password, subject,  --> | session cookie only; SignInLimit; PasswordHash
   |  digest                  | stores the hash of a random value: user, subject, digest, 2 minutes
   | <-- value                |
   | POST /gates/{id}/approve |
   |  signature: value    --> | takes it once, for this user, subject and digest --> command "signed"
```

- The password goes to one endpoint alone, in `asf-platform-portal` beside the sign-in, with the same limit for a name. It is never logged. The table is in the schema `portal`, as several control planes share it.
- The controllers of gates, scopes and releases take the value and give the command a `signed`. A `core` never sees a password; it refuses an approval without `signed` where one is needed. That also covers every other way in, such as Slack.
- `POST /signatures` refuses a bearer token: whoever stole one must not be able to sign.
- A signed decision stores its meaning in words that the factory sets, such as "I approve this change as code-owner", with name, role, time and digest.
- Only approvals are signed. Requesting changes or refusing stops something and needs none, so it stays possible from chat and with a token.

*Alternatives:* passkeys, which need enrolment and recovery; a signature in the request of the decision, which would send passwords to three contexts.

### 7. Settings of definitions

```yaml
iterations:
  required: true
  scope-approvers: [product-owner]
  signature: true            # new, for the scope and its changes
stages:
  - id: security
    gate:
      return-to: implement
      signature: true        # new
      approvers: { code-owner: 0, security: 2 }
release:                     # new, optional
  approvers: [release-manager, qa-lead]
  signature: true
  audit-pack: true
```

`false`, or no block, for all published versions, so these stay equal to their files. `requester` cannot approve a release. Only a definition that results in a change and has a stage for the specification can have `release`, as criteria come from there.

Governance reads `signature` from the workflow version of the work item when it opens a gate and stores it with the gate. The policy can add roles to that gate, and these sign too. The orchestrator does not know about signatures: its steps and `Action.OpenGate` stay as they are, and so does `dbos.application.version`. `CompiledWorkflow` is stored by steps, so a stored one without the new fields must still be read.

`ControlDifference` counts as less control: a signature that is gone, an approver of releases that is gone, no audit pack, no release.

### 8. The shipped versions

| | `standard@1.2.0` | `regulated@1.0.0` |
| --- | --- | --- |
| Stages | as 1.1.0 | specify, plan, implement (with tasks), test, review, security |
| Specification | requester | requester, signed |
| Change | code owner from tier 1, security from 2 | code owner at every tier, security from 2, signed |
| Iterations | as 1.1.0 | required, scope by product owner, signed; changes of it also by QA lead |
| Release | release manager | release manager and QA lead, signed, with audit pack |

The 12, 10 and 9 stages of the mockups include agents that do not exist, and *Merge*, *Release* and *Intake*, which are no stages here: people merge, a release has many work items, and the intent is the intake. Design and risk analysis can come with a later version of the template.

An installation with `ASF_WORKFLOW=standard` gets 1.2.0 for new work of the default project, with the same stages. The default project has no releases, so its `release` block has no effect and raises no warning about roles.

### 9. People who can sign

`Person` gets `canSign`: whether they have a password. `ProjectChecks` refuses a project in which a role that must sign has no member who can. It also names members who submit intents and cannot sign, if the specification needs a signature, as their work would wait for ever; that is a warning. The roles of `release` are checked like those of the scope.

### 10. Tags

`ReleaseSigned` reaches a subscription that pushes `TagReleaseCommand`, outside any workflow. For each repository it creates an annotated tag at `H`: the prefix of the repository (`releases.tag-prefix`, by default `v`) and the version. The message names project, version and digest, and no person.

- A tag that exists at the same commit counts as created, so a repeat is harmless.
- A tag at another commit is never moved. The release shows it, and since a signed version cannot change, it is cancelled and prepared again under another. Submitting checks this beforehand.
- A refusal by GitHub, such as a rule that protects tags, is shown with its reason, and an operator retries.
- *Contents: write*, which the App has, covers tags. Unlike the token of a workflow, that of an App starts workflows that listen for tags. Both were seen on GitHub (task 5.1, 2026-12-30): an installation token asked for with `contents: write` alone created an annotated tag (tag object, then reference) on the head of `main` and on an earlier commit of it that adds a file below `.github/workflows`, and a workflow with `on: push: tags` ran for both. The App has no `workflows` permission. Nothing differs from this decision. Not seen: a commit whose workflow files differ from those at the head of the default branch, and a rule that protects tags.

*Alternative:* a GitHub Release with the notes. It publishes text that agents wrote, to everybody if the repository is public.

### 11. Deployments

```yaml
github: acme/payments-core
releases:
  tag-prefix: v              # the default
  production: production     # the environment that counts; without it, deployments are only reported
```

`DeploymentPoller` runs next to `PullRequestPoller`, under the same kind of lease. For each repository with `production` and a tagged release it lists the newest 100 deployments, with an ETag, and asks for the status of those whose commit is that of a release and which have not ended. One that succeeded is recorded with environment, time and address. A deployment of an older release is recorded too, so a rollback is seen: the version in an environment is that of the latest successful deployment.

The credential has *Deployments: read* and nothing else, asked for by itself, as for reruns: adding it to the common set would cost an installation that lacks it the reading of checks.

`POST /projects/{key}/releases/{number}/deployments` reports one by hand, for pipelines that GitHub does not know. It names the caller, and is shown as reported. Reporting the same one twice records it once.

A deployment to production before the release was signed is recorded and marked. The factory could not have prevented it, and an auditor wants to see it.

A repository of a release is in production with its first successful deployment there, and the release once all of them are. `ReleaseDeployed` is recorded for each repository.

### 12. Work items and requirements

`ReleaseDeployed` reaches a subscription that pushes `RecordDeploymentCommand` of work management, which stores version and time for each work item, as `RecordCoverageCommand` stores coverage. So backlogs need no lookup in another context. `RequirementStatus` gets `DEPLOYED`: delivered, and all its work that was not cancelled is in production. A later rollback does not change it, and the page of the release shows it.

The status *verified* of the overview needs somebody to look at production. It waits for `respond-to-incidents`.

A work item stays `DONE` and shows its release and deployment beside it. A new status would touch the orchestrator, every list and every figure, and say nothing more.

### 13. Release notes

The factory computes the *list of changes*: by requirement, then work without one, then outside changes, with titles and pull requests. It is always shown and part of the digest, so nothing that an agent leaves out is hidden.

The role `release-writer` produces `release-notes@1.0.0`: a summary, and sections with entries that each name the work items they are about. It has no tools, so no sandbox opens. It gets titles, requirements and the summaries of approved specifications, fenced as data, for at most 200 work items. Agent execution checks the form. Change delivery, which knows the release, checks the content when the run ended: an entry that names an unknown work item rejects the draft, and a work item that no entry names is shown to the person.

It runs through `RunApi.requestProposal`, with the ID of the draft in place of a work item and the default budgets. `ProposalEnded` then has a second subscription. Iterations already ignore an ID that is not theirs, and releases do the same.

The notes of a release are plain text that people edit, at first the list of changes. A finished draft is offered next to the text and replaces it only when a person takes it.

### 14. The audit pack

`AuditPackComposer` writes the files when the release is submitted, before anybody signs, so that people sign what is in it:

| File | Holds |
| --- | --- |
| `manifest.json` | Format `asf-audit-pack/1`, release, commits, workflow and policy versions, and the SHA-256 of each file |
| `traceability.csv` | Requirement, version, criterion, work item, pull request, merge commit, tests or statement |
| `work-items/<id>.json` | Its provenance: runs with agent versions, gates and approvals, what people did, missing links |
| `reports/<id>.json` | Verifications, and the reports of Tester, Reviewer and Security |
| `scope.json`, `statements.json`, `notes.txt`, `outside-changes.json` | As named |

The hash of the manifest is part of the digest. The last signature adds `sign-off.json`, with the digest and the decisions, in the same transaction. Deployments come later and are not in the pack; the page of the release has them.

- The files are rows of a table that refuses `UPDATE`, `DELETE` and `TRUNCATE` by triggers, as `governance.audit_entry` does. A refused submission leaves its files behind, marked as such.
- The download is a ZIP made from the rows, the same bytes each time.
- Links that provenance names as missing are in the pack and in its manifest. They do not hold the release: what is not recorded cannot be recorded later.
- It has no conversations, tool arguments or prompts, only their hashes. Reports hold the words of agents and are marked so.
- Operators and auditors download it, and members who have an approver role of the release in the project. The matrix is on the page for everybody with access.

### 15. API

| Call | Who |
| --- | --- |
| `GET`, `POST /projects/{key}/releases`; `GET`, `PATCH .../releases/{number}` (commits, notes) | read: everybody with access; write: requesters and operators with access |
| `POST .../{number}/read`, `/drafts`, `/statements`, `/submit`, `/take-back`, `/cancel` | as write |
| `POST .../{number}/approve`, `/refuse` | who has the role in the project; 409 for another digest, 403 without a needed signature |
| `POST .../{number}/tags` (retry) | operators |
| `POST .../{number}/deployments` | as write |
| `GET .../{number}/audit-pack` | operators, auditors, approvers of the release |
| `GET /release-approvals` | everybody, for what they can decide |
| `POST /signatures` | everybody with a session |
| `GET /work-items/{id}/release` | everybody with access |

Changes name the revision that was read.

### 16. Figures and notifications

*Time to production* is a fourth figure: the median time from the intent to the first deployment to production, for work items deployed in the period. Lead time keeps ending with the merge, as before. Both follow the one filter of `DeliveryFigures`.

Channels gets a notice for a release that waits for the sign-off, to those who can decide, kept and corrected by `NotificationSweep` as for gates, with a link and no buttons. For a signed gate, the message has a link in place of the approve button.

## Risks / Trade-offs

- [The change is large] → Three parts are useful alone: signatures (groups 1 and 2), releases (3 to 7), audit packs and the template (8 and 9). Each group can be merged by itself.
- [A password entered again proves presence, not more] → Stated in the README. Whoever administers the database or the users file can forge a decision; this is no worse than today's audit trail.
- [A pipeline deploys without waiting for the tag] → Recorded and marked. The README says how to make a workflow deploy on tags only.
- [The Tester's word decides whether a criterion is covered] → Shown as such with the tests by name, and the build of the released commit must pass.
- [Statements become a habit that empties the check] → They have a name and a text, are shown first to those who sign, and are in the pack.
- [In a team where most changes are outside the factory, each needs a statement] → One statement can name several outside changes.
- [Regulated work stops when the requester has no password] → Named at the setup and on the gate.
- [A project changes to a workflow with fewer signatures right before the sign-off] → Only an operator can, it is in the journal, and the release names the version whose rules it followed.
- [Packs grow the database] → About as large as the provenance of the work; the README names the table for backups. Transcripts are not in it.
- [GitHub's comparison is slow or limited for long ranges] → Pages, a limit that is named, and a rate limit is retried as elsewhere.

## Migration Plan

1. Deploy the control plane and the portal; the other processes need no change. Migrations add tables and nullable columns.
2. The first start publishes `release-notes@1.0.0`, `release-writer@1.0.0`, `standard@1.2.0` and `regulated@1.0.0`. No project changes its version.
3. To use releases: give people the roles that the workflow names and a password if they sign, choose the version in the project, and name a starting commit at the first release. For deployments, set `releases.production` and accept *Deployments: read-only* in the installation.

To go back: finish or cancel open releases, decide open gates that need a signature, and let projects choose a version without `signature` or `release`. The previous release cannot read a definition with these settings, so remove the two files. It ignores the new tables; tags stay.
