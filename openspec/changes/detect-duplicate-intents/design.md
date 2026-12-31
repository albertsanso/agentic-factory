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

## Decisions

### A check that is asked before the intent

`POST /intents/similar` takes `repository` and `text`, stores nothing and returns at most 3 matches, best first: ID, title, status, stage, requester and time of receipt. It is a `POST` so that the text stays out of URLs and access logs.

The portal asks it on submit. Without matches, or if the check fails, it submits at once. With matches it shows them and waits for the person to open one or submit anyway.

Alternatives: `POST /intents` answering with a conflict until the caller acknowledges the matches, which breaks every existing client; a work item that waits for its requester, which needs a new state, transitions and a way out for requesters who never answer.

### Joining means opening the existing work

Joining creates nothing: the person follows the link to the existing work item. A work item keeps one requester, who alone approves its specification.

Alternative: followers who see and are told about the work. It needs storage, notification rules and a rule for who may follow, and can be added later.

### Words, compared in Java

A pure class in work-management core normalises both texts (case, accents, punctuation, stop words, plural endings) and scores the overlap of their words. The first line counts double. A match needs a minimum score and a minimum number of shared words, so that one common word does not make a match. Both limits come from labelled pairs of duplicates and near-misses that are a test resource.

Alternatives: a model through a run, which is slower, costs money for every submission and needs the check to become asynchronous; `pg_trgm` or full-text search, which would put the rule in SQL, where it is harder to test, with no better understanding of the words.

### What is compared

Work items of the same repository whose status is neither `DONE` nor `CANCELLED`, and whose kind is `CHANGE`. Reviews, diagnoses and requests for tests are left out. Reviews and diagnoses are marked on the row; requests for tests are known from their workflow, as in `FindWorkItemProgressQueryHandler`.

The text of work from a requirement is mostly what the factory wrote around it (`IntentText`), which would swamp the score. For it, compare the title and description of the requirement version and the title and text of the slice.

A new port reads the open work of one repository with its text. `WorkItemList` returns titles only and is not enough. A repository has few open work items, so reading all of them on each check is acceptable.

### Access

The repository is checked as on submission: one that is not configured, or whose project the caller has no access to, gets the same answer. Each match is also filtered by the project that the work item keeps, because a repository can have moved to another project since. The endpoint needs a rule for requesters in `SecurityConfiguration` and an entry in `SeparationTest`.

## Risks / Trade-offs

- [Rewordings and other languages are missed] → the portal does not claim that there is no duplicate; it only shows what it found. A model can replace the comparison behind the same endpoint, if it may answer slowly.
- [False matches annoy people] → minimum score and shared words, at most 3 matches, one click to submit anyway.
- [API clients do not ask] → accepted; the endpoint is there for them.
