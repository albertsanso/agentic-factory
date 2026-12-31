# Tasks

## 1. Comparison

- [ ] 1.1 Add `IntentSimilarity` (pure) to work-management core: normalise, score with the first line counting double, minimum score and shared words, at most 3, best first. Verify with `IntentSimilarityTest` over a resource of labelled duplicates and near-misses, among them empty texts and texts of stop words only
- [ ] 1.2 Describe the class and its rule in `asf-work-management-core/AGENTS.md`; verify the file names it

## 2. Similar open work

- [ ] 2.1 Add the port that reads the open work of a repository (status neither `DONE` nor `CANCELLED`, no review or diagnosis) with its text, and its JDBC implementation in persistence. Verify statuses, kinds and repository through the slice test of 2.3
- [ ] 2.2 Add `FindSimilarWorkQuery` and its handler in `application.findsimilarwork`: repository and access as on submission, matches filtered by the project of the work item, requests for tests left out, requirement work compared by requirement and slice text. Verify with a handler test that covers each scenario of the spec that the query answers
- [ ] 2.3 Add `POST /intents/similar`, register the handler in `BusConfiguration`, allow requesters in `SecurityConfiguration` and add it to `SeparationTest`. Verify with a control-plane slice test (match, no match, ended work, unknown and forbidden repository, nothing stored) and `SeparationTest`
- [ ] 2.4 Update the `AGENTS.md` files of work-management core, persistence and rest-api; verify `./mvnw test -pl asf-architecture-tests -am` passes

## 3. Portal

- [ ] 3.1 In `NewIntent.tsx`, ask on submit; show matches with links and "Submit anyway"; submit at once without matches or when the check fails; drop the matches when repository or text change. Verify with the portal tests for each of these
- [ ] 3.2 Add a step to `PortalIT`: a repeated intent shows the first work item, and both ways on work. Verify with `scripts/verify.sh portal`
- [ ] 3.3 Update `portal/AGENTS.md` and, where it describes submitting an intent, `README.md`; verify both name the check

## 4. Integration

- [ ] 4.1 Run `scripts/verify.sh all` and verify it passes
