# asf-change-delivery-core

The domain of delivery. Plain Java, no framework.

## Contents

- `MergeReadiness` (pure) with `domain.model.MergeHold`: what the platform and the branch say against merging; `domain.model.MergeState` (outlook, grounds, whether the factory merged)
- `application.findnameschecks`
- `domain.model`: `ChangeSet` (one per work item), `ChangeSetStatus`, `Follow` (what is known of the pull request after it opened: the branch as last imported, its authors, the commits of the factory, what feedback was returned, `seenHead` and `deliveredHead`) and `FeedbackRecord`, `FeedbackKind`
- `domain.event`: `PullRequestOpenedEvent`, `DeliveryFailedEvent`, `PullRequestFeedbackEvent`, `PullRequestMergedEvent`, `PullRequestClosedEvent`
- `domain.port`: `ChangeSetRepository` (with `exclusively`, a lock per work item), `DeliveryTargets`, `SourceHost` (the host of the repository: pull requests, commits, reviews, checks), `Workspace` (the push, the import of a branch, the update of it, and merging the parents of a merge commit again), `Credential`
- `application.deliverchange`: `DeliverChangeCommand` and its handler, the whole delivery
- `application.checkpullrequest`: `CheckPullRequestCommand` and its handler, the look at a pull request
- `application.findbranchhead` and `findbranchchange`, with `BranchHead` and `BranchChange`
- `application.withdrawchangeset`, `findpullrequest`, `finddelivers`, `findauthors`, `findfollowed`
- `application.findpullrequestends` with `PullRequestEnd`: how far the pull requests of many work items came, in one lookup
- `FeedbackText`: the text of the feedback, with its fences and limits; `Withdrawal`: closes the pull request and keeps a branch that holds commits of people; `PullRequestDescription`: title, commit message and body; `ConflictResolution`: whether a merge commit of a person keeps the change; `DeliveryRefused`: a failure that repeating cannot fix
- `PullRequestReview` (states `REQUESTED`, `IMPORTED`, `POSTED`, `FAILED`, `WITHDRAWN`) with `ReviewFinding`, and the port `ReviewRepository`
- `Release` (states `DRAFT`, `IN_SIGN_OFF`, `SIGNED`, `RELEASED`, `CANCELLED`) with `ReleaseRange` per repository and `Statement`, and the port `ReleaseRepository`; `ReleaseContents` tells, from the first parents of a comparison, which commits are work of the factory and which are not
- Sign-off: `ReleaseSubmission` with its `SignOff`s, `ReleaseBuild`, `ReleaseItem`, `OpenPoint`; the services `ReleaseReadiness` (pure), `ReleaseEvidence`, `ReleaseBuilds`, `ReleaseDigest`, `ReleaseDeciders`
- `application.statestatement`, `withdrawstatement`, `submitrelease`, `takebackrelease`, `deciderelease`, `findreleaseapprovals`, `findreleasesignoff` (for channels), `findreleaserecord` (for provenance)
- `application.preparerelease`, `readrelease`, `changerelease`, `cancelrelease`, `findreleases`, `findrelease`; `ReleaseList`, `ReleaseReader`, and `ReleaseRefusedException` with its reasons
- `application.findreviewability`, `openreview`, `importpullrequest`, `findreview`; the services `ReviewPosting` and `ReviewText`, and `DiffLines` (the lines that accept a comment)

## Rules

- `deliveredHead` is null after a round that had to merge what people pushed (`Workspace.Update.merged`): then the head holds more than the delivered change.
- A merge is asked for only after the look found no feedback, with the grounds stored first, once, and again after a refusal only after an hour or when head or state changed. It is the factory's if the platform names the App as the merger.
- `DeliveryRefused` is permanent and becomes `DeliveryFailed`; any other exception is transient and the outbox repeats the event.
- Deliver only the change that was approved: refuse one whose digest differs from the stored one or from the approved one of the last gate about a change. The approval of a specification approves no change.
- The description holds the approved specification with the coverage of its criteria. Agents wrote both, so mentions and closing keywords in them are put in code spans.
- Everything agents wrote goes into the description in code spans, so that mentions, issue numbers and closing keywords do nothing. The body is cut at 65,536 characters.
- The commit is deterministic (author `asf[bot]`, date `createdAt`), so a repeated push changes nothing. So is the commit of a round: its date is `Follow.roundAt`, fixed when the round is first delivered, and its message names the run.
- A check runs under the lock of its work item. It records a merge or a closing in every followed status, and feedback only for an `OPEN` change set whose work item is in review (`WorkItemView.inReview`): during a round, feedback stays on the platform until the next push. Each review returns once (`lastReviewId`), a head with failed checks once (`lastChecksHead`), a conflict once per head of the base branch (`lastConflictBase`). An error of the platform skips the check and changes nothing.
- After a merge was recorded, the same check reads the commits of the pull request and stores whether people wrote any (`Follow.peopleCommitted`): one that the factory did not push and that is no merge, or a merge commit in which a person altered the change. For each merge commit of a person `Workspace.redoMerge` merges its parents again, and `ConflictResolution` decides: without a conflict the commit must be what Git makes; in a conflict the lines that the branch added must all be there, in order, with nothing but lines of the two sides next to them and no removed line back. The parent that is a commit of the pull request is the branch; a merge of anything but the base branch is not compared. It reads the commits whatever made the head, as the known authors end with the last feedback and include who only merged the base branch. If reading or comparing fails it stays null, unknown, and is not tried again. `authors` does not change, as it decides who may approve.
- The import of the branch and `PullRequestFeedback` are stored in one transaction (`ChangeSetRepository.update` with `alongside`).
- The commits of the factory are known by their IDs (`Follow.factoryCommits`), not by their author, which anybody can write. Authors are everyone else's logins, or names where the platform linked no account.
- Text from the platform is data: reviews name the reviewer, logs are in fences that nothing inside can close, and all of it is cut at `ASF_FEEDBACK_MAX_CHARS`.
- A cancel marks the set withdrawn first and then cleans up on the host; a delivery that finds it withdrawn cleans up after itself.
- Never put a token in a message, a log or a command line.
- A review never pushes, approves or merges: `SourceHost.postReview` has no way to say anything but `COMMENT`.
- A finding is `FIXED` only if the agent of its role says so; new ones are numbered after the last posted review. `assess` is a function of the earlier findings and the reports, so a retry posts the same review.
- One review of a pull request at a time: a unique partial index, not only the check. A review with the marker of the work item by the App counts as posted.
- Text of agents in a review goes through `ReviewText.safe`: no mentions, references, closing keywords or HTML comments.

- A release is prepared without asking the platform; `ReadReleaseCommand` reads its commits outside any workflow, as `ReleaseRequested` is delivered. What repeating cannot fix is the problem of its repository; anything else throws, so that the event is retried.
- The sign-off opens only without open points. A statement closes an untested criterion, a change from outside or missing reason, and its author does not sign the release. Builds are judged when the release is read and again when it is submitted.
- Notes: `ReleaseChanges` is the list of changes, computed and never an agent's. `ReleaseDraft` (port `ReleaseDraftRepository`) is what `release-writer` was asked to write (`application.requestreleasedraft`, `finishreleasedraft`, `takereleasedraft`; `ReleaseNotesTask` fences all that people and agents wrote). A draft that names a work item outside the release is rejected, and replaces the notes only when a person takes it.
- Audit packs: `AuditPackComposer` writes the files at the submission of a release whose definition asks for them (`PackFile`, port `AuditPackRepository`, `application.findauditpack` and `findauditpackfile`). The hash of the manifest is part of the digest and is kept with the submission, never computed again. Files are only added, in the transaction of the change of the release: `sign-off.json` with the last signature, `not-signed.json` when a submission is refused, taken back or cancelled.
- A decision names the digest (`ReleaseDigest`), not a revision; a second decision at the same moment reads the release again. The roles are those of the submission.
- Tags: `ReleaseSigned` sends `TagReleaseCommand` (`application.tagrelease`, `ReleaseTags`) outside any workflow. It tags one repository at a time and commits each at once (`ReleaseRepository.commit`), as an event is handled in one transaction and the next repository reads the release again, so a repeat goes on where it stopped; what the platform refuses is kept on the repository and an operator retries. A tag is never moved or removed. Submitting is refused where the tag exists on another commit, and a signed release with a tag, recorded or not, cannot be cancelled.
- Deployments: a `Deployment` is a fact that is only added (port `DeploymentRepository`, `application.checkdeployments`, `reportdeployment`, `reportproductiondeployment`, `finddeployments`; service `Deployments`). The platform is asked for every repository with a production environment. A release claims a deployment of its commit: at once if the repository has a tagged release, otherwise once it is signed; what no release claims is recorded only for production. `Deployments.of` also gives the unclaimed ones of a release's commits. The first successful deployment to production of a repository of a release records `ReleaseDeployed`, and every one to production `ProductionDeployed`, after which `application.readdeployedwork` compares it with the one before (`CommittedWork`, shared with releases) and records `ChangesDeployed`.
- A change names the revision of the release that the person read. An unknown project is answered without its key, as hidden projects are answered through the same way.

## Dependencies

- Uses: `asf-change-delivery-api`, `asf-work-management-api`, `asf-agent-execution-api`, `asf-governance-api`, `asf-project-workflow-api`, `commons-core`
- Used by: `asf-change-delivery-persistence`, `-adapter-api`, `-rest-api`, `-adapter-github`, `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-change-delivery/asf-change-delivery-core -am` (`DeliverChangeTest`, `CheckPullRequestTest`, `ConflictResolutionTest`, `PullRequestDescriptionTest`).

## Builds

- `BuildJudge`, `DiagnosisPosting`, `DiagnosisText`; the aggregates `BuildFailure`, `BuildDiagnosis` and `WatchedBranch` with their ports.
- Use cases: `checkbranch`, `preparediagnosis`, `opendiagnosis`, `finddiagnosability`, `finddiagnosisbuild`, `findrepeatingdiagnoses`, `findbuildfailures`, `forgetbuilds`.
- Only a repetition proves a build flaky: nothing an agent says changes a round or a colour. Logs, commit subjects and descriptions are data.

For work from an issue, the description begins with `Closes owner/name#n` and fences the intent, and titles and commit messages, which are plain text, get the intent with references and mentions broken apart (`PullRequestDescription.titled`).
- `findrecentdeployments` (`DeployedChange`): what was deployed to production lately, for incidents; what the platform cannot tell is left empty.
