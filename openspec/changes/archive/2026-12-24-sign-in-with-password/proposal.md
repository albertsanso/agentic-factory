# Proposal

## Why

People sign in to the portal with their API token, 64 characters that nobody remembers and that are meant for programs. They expect a user name and a password.

## What Changes

- Sign in to the portal with a user name and a password. An API token no longer starts a session, and still works for the API.
- Store only a salted, slow hash of a password, in the users file.
- Set a password with `scripts/identities.sh set-password <name>`.
- Slow down guessing: after five wrong passwords for a name, the next try waits.
- End the sessions of a user when their password changes.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `service-authentication`: what starts and ends a session, and how passwords are kept
- `web-portal`: the login screen

## Impact

- **Affected:** `asf-platform-security`, `asf-platform-portal`, the users file of the control plane, `scripts/identities.sh`, the web portal. No migration, module or new process.
- **Roadmap phase:** 3
- **Depends on:** `add-web-portal`
- **Boundary:** an identity provider, changing a password in the portal and recovering a lost one are not part of it.

## Decided

- **No new role.** Somebody with every right is an `operator` with all approver roles. They still cannot approve the code of their own request: separation of duties has no exception.
- **A user without a password** can only call the API, as systems do.
