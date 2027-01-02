# portal

The web portal: an npm project, not a Maven module. React, TypeScript in strict mode and Vite. The control plane serves what it builds (`asf-platform-portal`). [README.md](../README.md#web-portal) says how to run it.

## Contents

- `src/api`: `client.ts` (every call, with the header `X-Asf-Portal`), `types.ts` (the answers, by hand), `queries.ts` (what is asked for, how often, and `useSend` for everything that changes something), `examples/` (answers for the tests)
- `src/shell`: the frame of every page: sign-in, navigation, who is signed in, what is out of date; `Page.tsx` is the title of a page
- `src/components`: `Status`, `Missing` and `Tier`, `Untrusted` and `Words`, `Problem`, `Card` and `Loaded`, `Dialog`, times and money
- `src/components/Preview.tsx`: the preview of a work item, on its page and on that of an approval: start, open, stop, version and time, and the output of a failed start as untrusted text. Shown only where the factory says that one can be started (`startable`) or one ran. Opening asks for a fresh visit and loads it in a new tab, which is opened at the click and given no opener
- `src/components/specification.tsx`: a specification, the difference of its criteria to the version before, and their coverage
- `src/diff`: `patch.ts` reads a patch strictly, `Changes.tsx` shows it; `lines.ts` computes the difference of two texts by line
- `src/pages`: `Dashboard.tsx`, the first page (`NeedsYou.tsx`: gates, scopes and blocked work in one list; `FigureTiles.tsx`: the key figures; `reporting.ts`: period and projects in the address, and what each figure measures), `Figures.tsx` (the work items behind a figure), work items, one work item (`Tasks.tsx`: the tasks of its plan), new intent (`NewIntent.tsx`, which first asks for similar open work with `similarWork` of `client.ts`, and submits at once if there is none or no answer within 3 seconds), approvals, one approval (`Approval.tsx` for a change, `SpecificationApproval.tsx` for a specification, `Decide.tsx` for both), projects (`Projects.tsx`: the list and one project; `ProjectSetup.tsx`: the setup in four steps, whose entries are kept as a draft by the factory; `ProjectChange.tsx`; `ProjectFields.tsx` and `projectForm.ts` for both)
- `src/pages`, planning: `Backlog.tsx`, `Requirement.tsx`, `RequirementForm.tsx`, `SplitRequirement.tsx`; `Iterations.tsx` (all, and the next plan), `Iteration.tsx` (one), with `IterationPlan.tsx` (goal, capacity, scope, backlog, proposal), `IterationCapacity.tsx`, `ScopeChange.tsx`, `IterationReport.tsx` (report and closing) and `DecideScope.tsx`, which sends a decision only for the digest that was first shown
- `src/pages`, campaigns: `Campaigns.tsx` (all), `CampaignForm.tsx` (a new one, and changing one that has not started), `Campaign.tsx` (one), with `CampaignRepositories.tsx` (the search, the choice of repositories and pilot, and the start, which names all that it does) and `CampaignStatus.tsx` (where a started one stands, the repositories that need a person first, its actions through `Decide` of `AgentActions.tsx`, and the budget). Only operators and auditors reach them; the work item of a requester names the title without a link
- `src/pages`, incidents: `Incidents.tsx` (all) and `Incident.tsx` (one: report, action with its outcome and recovery, deployments, alerts). A hotfix and closing are offered only as the `actions` of the incident say; the approval of an action is that of any gate (`Approval.tsx`). Every word of an alert is `Untrusted`. Runbooks are approved over the API only
- `src/pages`, releases: `Releases.tsx` (of a project, and preparing one), `Release.tsx` (what holds the sign-off first, then commits, work items with their criteria, outside changes, statements, notes, decisions and the audit pack) and `DecideRelease.tsx`, which like `DecideScope.tsx` sends a decision only for the digest that was first shown. The page of a work item says which release holds it
- `src/pages`, agents: `Agents.tsx` (versions in use, running canaries), `AgentRole.tsx` (one role), `AgentCompare.tsx` and `VersionDifference.tsx` (two versions), `Canary.tsx` (a canary and its comparison, without a verdict in words or colour), `AgentActions.tsx` (every decision goes through `Decide`, which names its effect on new work and on work in progress), `NewAgentVersion.tsx` (the form, which says of each external tool what its server wrote and why it is withheld; it asks before it is left with changes), `agentWords.tsx`
- `src/pages`, workflows: `Workflows.tsx` (versions and drafts, one version, starting a draft, retiring), `WorkflowDraft.tsx` (the editor, which asks before it is left with changes), `WorkflowStage.tsx` (one stage, with what is demanded), `WorkflowChecks.tsx` (checks and recent work, computed), `WorkflowPublish.tsx`, `workflowWords.tsx`
- `src/pages`, runs: `Runs.tsx` (all runs, filters in the address), `Run.tsx` (totals, steps by attempt, replays, download, replay and stop) and `RunStep.tsx` (the selected step). The content of a step is asked for only when it is opened, as each read is recorded: `queries.runStep` is never renewed by itself, and `useSend` leaves it alone. `RunId.tsx` links to a run for those who may follow it
- `src/test`: `FakeFactory` stands in for the control plane, `git.ts` makes patches with a real `git`

- `src/shell/AutomaticMerging.tsx`: the switch of automatic merging on every page; `src/pages/MergeSample.tsx`: the review of a change that the factory merged, reached from `NeedsYou` and the work item

## Commands

`npm ci --ignore-scripts`, then `npm run typecheck`, `lint`, `test`, `build` or `dev`. `scripts/verify.sh portal` runs all of them and then `PortalIT` (`asf-e2e-tests`) in a browser.

## Conventions for all screens

- **The server decides.** What a person may do comes from the API: `actions` of a work item, `decidable` of a gate, `actions` and `mayDecide` of an agent, `role` of the session, `choosable` of a template, the problems of `POST /project-checks`. Never repeat such a rule here.
- **A status goes through `Status`**, which has words and a colour for each. Amber means only that a person must act. A status that is not known is shown by its name, in grey.
- **A missing value goes through `Missing`** and says why. Never show it as zero or as passed; a cost that is not complete is a lower bound and says so.
- **Text that agents, repositories or people wrote goes through `Untrusted` or `Words`**, paths through `onePath`. No Markdown, no `dangerouslySetInnerHTML` (a lint rule refuses it). Links only through `OutsideLink`, and only from fields that the factory sets.
- **Nothing is loaded from elsewhere**: fonts and icons are bundled. The Content Security Policy (`PortalPages`) forbids inline scripts, and nothing is kept in the storage of the browser.
- **Polling has one pace**, in `queries.ts`. A large answer is not polled, nor are the figures of delivery, which have a button instead. An update must not move the focus, the scroll position or a text being written.
- **What changes something uses `useSend`**: it sends once however often a button is pressed, shows the message of the API when it is refused, and loads the state again. Name the effect of a button before it is pressed.
- **Keyboard, screen reader, 360 pixels**: use the elements of HTML, label every field (with a `label` that holds only its name; a hint is tied by `aria-describedby`), move the focus to what is missing, and keep everything but the lines of a change within the width. The tests run axe on every page.
- **A signature** is asked for where the server says `needsSignature`: `pages/signing.tsx` sends the password to `POST /signatures` alone and keeps it nowhere. Never decide in the portal whether one is needed.

## Rules

- A new screen adds a route in `App.tsx` and its entry in the navigation of `Shell.tsx`, only once its data exists.
- An answer that changes: change the Java record, `types.ts` and the example together. `PortalExamplesTest` (`asf-control-plane-runtime`) fails if an example has other fields than its record, and its table names the record of each file.
- Versions are pinned in the lock file. A new dependency needs a reason in the review. ESLint stays at 9 until `eslint-plugin-jsx-a11y` supports 10.
- `npm run build` must not put anything inline (`assetsInlineLimit: 0`): the policy would refuse it.
