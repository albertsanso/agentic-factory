# Tasks

## 1. Passwords and sessions

- [x] 1.1 Add `PasswordHash` and `set-password` to `scripts/identities.sh`. Verify that Java checks what the script writes, with characters that a shell or YAML could change, that only the entry of the user changes, and what is refused.
- [x] 1.2 Read `password` from the users file. Verify that one that is no hash stops the start without being repeated.
- [x] 1.3 Start sessions with name and password, and point them to the key of the user. Verify in `FirstSliceTest` each refusal, that they are alike, and that the log holds no password; and in `PortalTest` that a replaced password or token ends a session.
- [x] 1.4 Add `SignInLimit`. Verify the pause, that the right password is not checked during it, and that others and API tokens are not affected.

## 2. Portal and documentation

- [x] 2.1 Ask for user name and password on the login screen and when a session ends. Verify in the tests of the shell and in `PortalIT` the errors, the focus, axe and that the browser keeps neither.
- [x] 2.2 Update the README with the upgrade and the way back, and the `AGENTS.md` of each module. Verify that `ReadmeChecksTest` passes.
- [ ] 2.3 Run `scripts/verify.sh all RecoveryIT UpgradeIT` and `openspec validate --all --strict`, and verify that both pass.
