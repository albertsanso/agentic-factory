# Tasks

## 1. Comparison

- [x] 1.1 Add `IntentSimilarity` (pure) to work-management core with the score of design.md: words weighted by line, divided by the lighter text, minimum score and shared words, equal texts always a match, at most 3, best first and then newest. Verify with `IntentSimilarityTest` over a resource of labelled duplicates and near-misses, among them equal texts of one word and of stop words only, texts without any word, and short intents whose words occur in a long, different text
- [x] 1.2 Describe the class and its rule in `asf-work-management-core/AGENTS.md`; verify the file names it

## 2. Similar open work

- [x] 2.1 Move the rule that recognises requests for tests from `FindWorkItemProgressQueryHandler` to `WorkItemKind`, without a change of behaviour. Verify `FindWorkItemProgressQueryHandlerTest` passes unchanged
- [x] 2.2 Add the port that reads the open work of a repository in given projects (status neither `DONE` nor `CANCELLED`, no review or diagnosis) with its workflow version and the text to compare: slice title and text if the requirement version is split, its title and description if not, otherwise the text of the work item. Add its JDBC implementation in persistence. Verify through the slice test of 2.4
- [x] 2.3 Add `FindSimilarWorkQuery` and its handler in `application.findsimilarwork`: repository and access as on submission, projects filtered before the best 3 are chosen, requests for tests left out. Verify with a handler test that covers each scenario of the spec that the query answers
- [x] 2.4 Add `POST /intents/similar` (400 without repository or text and for an unknown or forbidden repository, 503 when the repositories cannot be read), register the handler in `BusConfiguration`, allow requesters and operators in `SecurityConfiguration`, and add it to `FirstSliceTest.ALLOWED` and `SeparationTest`. Verify with both tests and a control-plane slice test: match, no match, each open status, ended work, review, diagnosis, request for tests, work of a split and of an unsplit requirement, unknown and forbidden repository, repository that moved, nothing stored
- [x] 2.5 Update the `AGENTS.md` files of work-management core, persistence and rest-api; verify `./mvnw clean test -pl asf-architecture-tests -am` passes

## 3. Portal

- [x] 3.1 Add the type of the answer and an example `similar-work` in `portal/src/api/examples`, and its entry in `PortalExamplesTest`. Verify that test passes
- [x] 3.2 In `NewIntent.tsx`, ask on submit, with a limit of 3 seconds and without `useSend`; lock the form while asking; show matches with links and "Submit anyway"; submit at once without matches or when the check fails; drop the matches when repository or text change. Verify with portal tests for each of these, and for a double click that submits once
- [x] 3.3 Add a step to `PortalIT`: a repeated intent shows the first work item, and both ways on work. Give the existing tests that submit through the form texts that do not match each other. Verify with `scripts/verify.sh portal`
- [x] 3.4 Update `portal/AGENTS.md` and, where it describes submitting an intent, `README.md`; verify both name the check

## 4. Integration

- [x] 4.1 Run `scripts/verify.sh all` and verify it passes
