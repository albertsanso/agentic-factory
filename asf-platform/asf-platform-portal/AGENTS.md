# asf-platform-portal

The sign-in of the web portal and the serving of its files, for the control plane. The portal itself is [portal](../../portal/AGENTS.md).

## Contents

- `PortalConfiguration`: what a process imports to serve the portal; it defines `PortalUsers` and opens the paths in its `AccessRules`
- `PortalFiles`: the directory of `ASF_PORTAL_DIR`, or none; one without `index.html` stops the start
- `PortalPages`: serves it under `/portal`, with the Content Security Policy; a path that names no file gets `index.html`, a missing asset 404
- `SessionStore`: the sessions, plain JDBC in the schema `portal`: the SHA-256 of the value of the session and the key of its user, never the value
- `SessionCookie`: the `CredentialSource` of the process: a bearer token first, else the cookie `asf_session`
- `PortalSessions`: which session a request uses (as the hash of its value, no credential), and whether it still stands; previews ask at each request
- `SignInLimit`: refuses to check passwords for a name after five wrong ones in a row, and checks at most two at once
- `SessionController`: `POST`, `GET` and `DELETE /session`
- `PortalUsers`: the users, implemented by the runtime
- `SignatureController`: `POST /signatures`, which confirms a signature with the password; `SignatureStore` implements `Signatures` of the kernel, in the schema `portal`

## Rules

- A session holds neither a name nor a right: each request looks up the user of its key (`PortalUser.sessionKey`), which changes with the password and the API token, so a removed user or a replaced password or token ends it. The column is still called `token_sha256`.
- With the cookie, every method but `GET` and `HEAD` needs the header `X-Asf-Portal`. A page of another origin cannot send it, as no CORS is configured: never configure CORS for the control plane.
- Two cookies named `asf_session` are neither used: a page under a domain above could plant one.
- A bearer token is never replaced by the cookie, and a session is no bearer token.
- The paths that everybody may ask for ignore the cookie, or a session that has ended would keep people from the login screen.
- Without a portal no session starts and none is accepted.
- `PortalUsers.signIn` must take as long for a name that nobody has as for a wrong password.
- No message, log or `toString` holds a password, a token or a session, and a refused sign-in does not say why.
- A password for a signature is taken by `POST /signatures` alone, only with a session and never with a bearer token, under the same `SignInLimit` as the sign-in. A confirmation counts once, for two minutes, for one person, subject and digest; the controllers of decisions redeem it and give their command `signed`. A `core` never sees a password. Nothing there answers 401, as the session goes on.
- Uses only `asf-platform-*` (an ArchUnit rule). Not part of `asf-platform-web`, which processes without a database use.
- Owns the schema `portal` (`src/main/resources/db/migration/portal`).

## Dependencies

- Uses: `asf-platform-web`
- Used by: `asf-control-plane-runtime`

## Tests

`./mvnw test -pl asf-platform/asf-platform-portal -am` (`SignInLimitTest`; `SessionStoreTest` and `SignatureTest`, with PostgreSQL in Testcontainers). `PortalTest` and `FirstSliceTest` (`asf-control-plane-runtime`) cover the serving, the headers, the cookie, restarts and the rights with a session, `PortalIT` (`asf-e2e-tests`) the browser.
