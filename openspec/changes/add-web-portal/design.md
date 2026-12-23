# Design

## Context

See [proposal.md](proposal.md) for the motivation. What shapes the approach:

- `TokenSecurity` (`asf-platform-web`) reads a bearer token from the header, has neither sessions nor CSRF protection, and is shared by three runtimes. `ApiUsers` finds the user of a token by its SHA-256 hash, and users are read at startup.
- The API has no list of work items. `WorkItemDetails` already holds requester, clarifications and rework rounds, but `WorkItemResponse` leaves them out. Which actions are allowed is known only to the methods of `WorkItem`, which throw.
- `Workflows.find` returns the stages and gates of any published version.
- `Gate.canDecide`, which filters the list of gates, ignores commits of people. `Gate.requireDecidable`, which guards decisions, does not.
- `RunCosts.ofWorkItem` and `GateRecords.find` answer for one work item at a time.
- A gate names the digest of its change. `GET /work-items/{id}/changes` returns the latest change with its digest in `X-Change-Digest`. While a gate is open no run starts, so the two agree.
- A change can have 20 MB, and is raw bytes in any encoding.
- Any user sees all work, and there are no projects.
- `replicate-control-plane` will run several control planes, so nothing about a session may live in the memory of one.
- `ASF_PUBLIC_URL` is the address of the factory behind a proxy that ends TLS.

## Goals / Non-Goals

**Goals:**

- The rules on who may do what stay in the control plane. The portal shows them and repeats none.
- The Java build, its tests and the API work without Node.
- A later screen adds a route, and needs no decision made here again.

**Non-Goals:**

- A second API for the portal. It uses the public one, so scripts gain what it needs too.
- Editing users, or showing tokens.
- Translations. The portal is in English, like the messages of the API that it shows.
- Offline use.

## Decisions

### 1. The control plane serves the portal

```
browser --- /portal/**  ------> static files (ASF_PORTAL_DIR), no sign-in
        --- /session    ------> start, read and end a session
        --- /work-items, ... -> public API, with the session cookie
scripts --- /work-items, ... -> public API, with a bearer token
```

One origin needs no CORS, and allows a cookie with `SameSite=Strict`. The files are configuration of the process like `config/agents`: `ASF_PORTAL_DIR` names the directory. Without it the control plane serves no portal, refuses `POST /session` and logs that. With a directory that has no `index.html` it does not start.

Paths below `/portal` that name no file get `index.html`, so that links to a page work; paths below `/portal/assets` get 404. `/` leads to `/portal/`. Assets have a hash in their name and may be cached for ever, `index.html` never.

*Alternatives:* files inside the jar would make the Java build need Node or carry generated files in Git. A process of its own would need the users and a right to act for them, for no gain in trust.

### 2. A session is a row that points to a token

`POST /session {token}` looks the token up in `ApiUsers`. If it is known, it stores a row and sets the cookie:

| | |
| --- | --- |
| Row `portal.session` | SHA-256 of the session value, SHA-256 of the API token, start, end |
| Cookie `asf_session` | `asfs_` and 32 random bytes; `HttpOnly`, `SameSite=Strict`, `Path=/`, and `Secure` when `ASF_PUBLIC_URL` is an `https` address |

Each request finds the row by the hash and then the user by the hash of the token, so the result is the same `Caller` with the same authorities. The access rules, the audit journal and governance do not notice a difference. A user who was removed, or whose token was replaced, is not found, which ends their sessions without a list to maintain.

A session lasts `asf.portal.session` (12 hours, `ASF_PORTAL_SESSION`) from its start and is not extended, so reading needs no write. Ended rows are deleted when a new session starts.

`GET /session` answers name, role and approver roles. `DELETE /session` deletes the row and the cookie.

*Alternatives:* the token in `sessionStorage`, sent as a bearer token: no server code, but any script that gets into the page takes a token without an end. A signed cookie without a row: signing out would not end it. Sessions of the servlet container: lost at a restart, and not shared by replicas. Spring Session: a dependency and two tables for one lookup.

### 3. CSRF is stopped by a header

`TokenSecurity` takes the credential from a new `CredentialSource`; the default reads the bearer token as today. The control plane defines one that falls back to the cookie. With a cookie, every method except `GET` and `HEAD` also needs the header `X-Asf-Portal`, or the request is refused. `POST /session` needs it too, so no other site can sign somebody in under another name. A page of another origin cannot send that header, as no CORS is configured, and `SameSite=Strict` is the second barrier.

A request with a bearer token never uses the cookie, so scripts change nothing. The other runtimes keep the default source and cannot accept a cookie.

*Alternative:* the CSRF tokens of Spring Security. They need a token to be fetched and sent back, and an exception for scripts.

### 4. A module for the sign-in

`asf-platform-portal` holds the session store (plain JDBC, schema `portal`), the credential source, the controller of `/session` and the serving of the files. It knows users only through an interface that the runtime implements with `ApiUsers`. It is not part of `asf-platform-web`, which the LLM gateway and execution use too and which must not bring a database there.

### 5. What the API gains

| Request | Change |
| --- | --- |
| `GET /work-items?repository=&stage=&status=&before=&limit=` | New: a page of 25, at most 100, newest first, with `next` |
| `GET /work-items/{id}` | Also requester, time, kind of work, rework rounds, clarifications, `actions` and `stages` |
| `GET /gates/{id}` and `GET /work-items/{id}/gates` | Also `decidable`: the roles for which the caller can decide now, or the reason why for none |
| `GET /gates` | Same rules as a decision |

Fields are only added, so scripts keep working. All are open to requesters, operators and auditors.

**The list** pages by time of arrival and ID, not by number, so that new work moves nothing. `next` is that pair, opaque to callers. `status` may be repeated; an unknown one is a 400. Each entry has the first line of the description, status, stage, reason of a block, requester, time, tier and cost. Tier and cost come from governance and agent execution through new methods that answer for many work items at once, one call each per page. They are `null` when unknown, and the cost says whether it is complete.

**`actions`** is what the state allows, whoever asks: `WorkItem.allowedActions()`. The guards of the action methods use the same function, so the two cannot differ. The portal hides them from auditors by the role in `GET /session`; the server refuses them anyway.

**`stages`** lists the stages of the work item's own workflow version, each `DONE`, `CURRENT` or `UPCOMING`, with the approver roles of its gate and the tier from which each is needed. Stages before the current one are done and later ones upcoming, so work that returned shows this by itself. In delivery, in review and when done, all are done. A cancelled item keeps the stage it had reached.

**`decidable`** comes from one method of `Gate` that returns the roles or a `GateRejection`; `canDecide` and `requireDecidable` are rewritten to use it. Its text is the message that the decision would have been refused with.

*Alternative:* a read model fed by events, which `add-factory-dashboard` plans for its figures. A page of 25 needs three queries, so it is not needed yet.

### 6. Pages poll

Open pages ask again every 5 seconds, only while the tab is visible, and at once when it becomes visible or after an action. The number of open gates is polled on every page. Changes are the only large answer: they are fetched again only when the run or the gate they belong to differs. After a failure the page keeps its content, says since when it is out of date, and waits longer between tries, up to a minute.

*Alternative:* server-sent events. They need a connection per tab, a fan-out from the outbox to each replica and a poll as a fallback, to be faster by a few seconds where stages take minutes.

### 7. The portal project

`portal/` is an npm project next to the Maven modules, as the [structure document](../../../docs/requirements/project-structure-and-modules.md) intends: React, TypeScript in strict mode, Vite.

| Concern | Choice |
| --- | --- |
| Routes | React Router: `/portal/login`, `/work-items`, `/work-items/{id}`, `/approvals`, `/approvals/{id}`, `/new` |
| Data, polling, repeated requests | TanStack Query |
| Diffs | A strict reader of our own for the files of a patch, and `react-diff-view` for the lines of an opened file: its parser reads paths with blanks or quotes wrongly |
| Style | CSS modules, with the colours, sizes and fonts of the mockups as variables; Inter and JetBrains Mono are bundled |
| Tests | Vitest and Testing Library, axe for accessibility, Playwright for the whole |

Exact versions are pinned in the lock file. `npm ci --ignore-scripts` installs them, so no package runs code at installation. A new dependency needs a reason in the review.

The navigation shows only entries that exist: Work items, Approvals with their number, and New intent. Later changes add theirs.

**Conventions for all screens**, written down in `portal/AGENTS.md`: every status goes through one component that maps it to words and a colour; amber is only for what waits for a person (`BLOCKED`, `AWAITING_APPROVAL`, `IN_REVIEW`); a missing value goes through one component that says why; an unknown status of a newer server is shown by its name, in grey.

### 8. Nothing that agents wrote is trusted

- React escapes text. `dangerouslySetInnerHTML` is forbidden by a lint rule. Reports are shown as plain text with line breaks, not as Markdown, so there are no links or images to filter.
- Links are made only from fields that the factory sets (pull request, review), and only if they start with `https://`.
- `/portal` is answered with a Content Security Policy that allows only its own origin and forbids inline scripts and frames, and with `nosniff` and `Referrer-Policy: no-referrer`. If something slips through, it can load nothing and send nothing elsewhere.
- API answers get `nosniff` too, as a patch is raw content on the same origin.
- Control, bidirectional and zero-width characters in changes, reports and descriptions are replaced by visible marks.

### 9. The diff at a gate

The page fetches the change and compares `X-Change-Digest` with the digest of the gate. If they differ or the patch cannot be parsed, it offers the download and no buttons. The decision sends the digest that the page received with the change, so an approval always names what was shown.

The patch is read as bytes and decoded as UTF-8; bytes that are not valid are shown as marks. Files with more than 500 changed lines are closed at first and say how many lines they have, and so are all files beyond the first 50. Binary files, renames and changes of mode are listed in words. Which files are open stays as it is when the page polls.

Below the diff stand the open findings of the verifications and reports, the evidence of the gate, the reasons of the tier and the authors. The buttons come last and name their effect, such as "Approve as code-owner" with "security must approve too".

### 10. Building, testing and shipping

- **`scripts/verify.sh portal`** is a new part, and so a new job of CI: install, type check, lint, unit tests, build, then `PortalIT` in `asf-e2e-tests` with Playwright for Java against the five processes and `FakeClaude`. `PortalIT` is excluded from a plain `./mvnw verify`, like `UpgradeIT`, so that it needs no Node. `verify.sh all` includes the part and says so if Node is missing.
- **The types of the API** are written by hand. Example answers under `portal/src/api/examples` feed the unit tests, and `PortalExamplesTest` in the control plane checks that each has exactly the fields of its Java record. A renamed field fails the build before `PortalIT` runs.
- **`deploy/build.sh`** builds the portal in a Node container pinned by digest, so that the host needs no Node, and copies the result into the image of the control plane, where `ASF_PORTAL_DIR` points to it. The other images do not change.
- **For development**, `npm run dev` serves the portal and passes API calls on to `localhost:8080`.
- **Pull requests** link to `/portal/work-items/{id}` when the portal is served, and to the API as today otherwise. Links in existing pull requests stay.

## Risks / Trade-offs

- [People paste a token without an end into a web page] → The page is served by the factory itself, sends it once and keeps it nowhere. The input is of type password, so that a password manager can hold it. An identity provider would remove it.
- [Without TLS, token and session can be read on the network] → The control plane listens on the local machine by default and already warns otherwise. The README asks for TLS and `ASF_PUBLIC_URL` before the portal is offered to others.
- [Behind TLS but without `ASF_PUBLIC_URL`, the cookie is not `Secure`] → The log at the start says whether it is, and the README names it next to the proxy.
- [A user removed from the file keeps access until the restart] → As with tokens today.
- [Many open tabs poll the database] → Hidden tabs do not poll, and the list needs three queries on indexed columns. The interval is one constant.
- [Hand-written types drift] → `PortalExamplesTest` and `PortalIT`.
- [npm packages are a new way in] → Few, pinned, without installation scripts, built in a container. The Content Security Policy keeps a bad one from sending data elsewhere, but it could still act as the user.
- [Findings to accept and budgets to raise still need the API] → The page of the blocked work item says which call is needed and who may make it.

## Migration Plan

1. Deploy the release. The migration adds the schema `portal` and an index; nothing else in the database changes, and no workflow has to finish first.
2. If others than the local machine use the factory, check that `ASF_PUBLIC_URL` is its `https` address.

To go back, deploy the old release. It ignores the schema `portal`. Links in pull requests that were opened meanwhile then lead to a path that it refuses.
