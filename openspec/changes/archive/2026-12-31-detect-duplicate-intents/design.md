# Design

## Context

`POST /intents` creates the work item and records `IntentReceived` in one transaction, and agents start on it. There is no step between in which a new intent could wait. The control plane never calls a model directly: model work needs a run, an agent version and a budget, and its answer comes later. See proposal.md for the motivation.

## Goals / Non-Goals

**Goals:**

- A person who submits work in the portal sees open work that asks for the same before anything is created.
- No new state, event, migration or process.

**Non-Goals:**

- Refusing or holding an intent. `POST /intents` does not change.
- A second requester of a work item, or telling anyone who decided not to submit.
- Comparing by meaning (model, embeddings) or across repositories.
- Showing matches for intents that arrive with nobody waiting. No such channel exists yet; `sync-issue-trackers` can show the same matches on the work item.
- Catching two equal intents that are submitted at the same moment.
- Requirements whose work has not started. They are not work items yet, and the backlog shows them.
- Checking the work that the factory creates from requirements.

## Decisions

### A check that is asked before the intent

`POST /intents/similar` takes `repository` and `text`, stores nothing and returns at most 3 matches, best first: ID, title, status, stage, requester and time of receipt. It is a `POST` so that the text stays out of URLs and access logs.

The portal asks it on submit. Without matches, or if the check fails or takes longer than 3 seconds, it submits at once. With matches it shows them and waits for the person to open one or submit anyway. The links open in a new tab, so that the text is not lost while the person looks at a match. If the person leaves the page during the check, nothing is submitted. What is submitted is what was checked: the form cannot be edited or sent again while the check runs, and a change of repository or text afterwards drops the matches, so that the next submit asks again.

The button that submits anyway is another one, below the matches: the second click of a double click must not meet it.

The check does not go through `useSend`, which reloads every query of the page after each call and is meant for changes.

Alternatives: `POST /intents` answering with a conflict until the caller acknowledges the matches, which breaks every existing client; a work item that waits for its requester, which needs a new state, transitions and a way out for requesters who never answer.

### Joining means opening the existing work

Joining creates nothing: the person follows the link to the existing work item. A work item keeps one requester, who alone approves its specification.

Alternative: followers who see and are told about the work. It needs storage, notification rules and a rule for who may follow, and can be added later.

### Words, compared in Java

A pure class in work-management core reduces each text to its set of words: without case, accents, punctuation, English stop words and plural endings. A word of the first line weighs 2, any other 1. The score is the weight of the shared words (the lower of the two weights) divided by the weight of the lighter text, so that a one-line intent can match a long description of the same work.

A match needs a minimum score and a minimum number of shared words, so that one common word does not make a match. Both limits come from labelled pairs of duplicates and near-misses that are a test resource. Among the near-misses are short intents whose words all occur in a long, different text, which this score favours.

Two texts that are equal apart from case, accents, punctuation and white space always match, whatever the limits say. Otherwise a repeated "Fix login" would have too few words to be found. They come before every other match. Equal scores are ordered by time, newest first.

Alternatives: a model through a run, which is slower, costs money for every submission and needs the check to become asynchronous; `pg_trgm` or full-text search, which would put the rule in SQL, where it is harder to test, with no better understanding of the words.

### What is compared

Work items of the same repository whose status is neither `DONE` nor `CANCELLED`, and whose kind is `CHANGE`. Reviews, diagnoses and requests for tests are left out. Reviews and diagnoses are marked on the row. Requests for tests are known only from the stages of their workflow version, a rule that is private to `FindWorkItemProgressQueryHandler`. Use cases do not use each other, so the rule moves to `WorkItemKind`, where both handlers use it.

The text of work from a requirement is mostly what the factory wrote around it (`IntentText`), which would swamp the score. For it, compare what people see as the work:

- If the requirement version is split, the title of the slice as the first line, and its text. The description of the requirement is left out: all slices share it, so one intent would match every slice and fill the three places.
- If it is not split, the title and the description of the version. No slice is stored then.

The match shows the title of the work item in both cases.

A new port reads the open work of one repository with its text and workflow version, joined with the requirement version and slice. `WorkItemList` returns titles only and is not enough. A repository has few open work items, so reading all of them on each check is acceptable.

### Access

The repository is checked as on submission: one that is not configured, or whose project the caller has no access to, gets the same answer. The work is also filtered by the project that the work item keeps, because a repository can have moved to another project since. This happens before the best 3 are chosen, or hidden work would push out visible matches.

Whoever may submit may ask: requesters and operators, as for `POST /intents`. A rule for requesters alone would go unnoticed, as the portal submits when the check fails. The endpoint needs that rule in `SecurityConfiguration`, and entries in `FirstSliceTest.ALLOWED` and `SeparationTest`.

If the configured repositories cannot be read, the answer is 503, as on submission. A missing `urgentReason` is no reason to refuse the check.

## Risks / Trade-offs

- [Rewordings are missed, and in other languages than English stop words count as words] → the portal does not claim that there is no duplicate; it only shows what it found. A model can replace the comparison behind the same endpoint, if it may answer slowly.
- [False matches annoy people] → minimum score and shared words, at most 3 matches, one click to submit anyway.
- [Tests of the portal that submit similar texts to one repository stop at the matches] → `PortalIT` shares one factory, and "Pull request intent: from the dashboard" and "Pull request intent: for the new project" share most of their words. Give such tests distinct texts.
- [The check delays each submission] → it reads one repository, and the portal waits at most 3 seconds.
- [API clients do not ask] → accepted; the endpoint is there for them.
