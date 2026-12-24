# Design

## Decisions

### 1. The users file keeps the password

An entry gets an optional `password: "pbkdf2-sha256:600000:<salt>:<hash>"`. Users, roles and tokens are there already, and the control plane reads it at startup. A token is random, so one round of SHA-256 is enough for it; a password can be guessed, so its hash is slow on purpose. PBKDF2 is in the JDK and in every OpenSSL that the script needs, so there is no new dependency. The script reads the password from the terminal or its input, never from an argument, which every user of the machine can see.

*Alternative:* Argon2 or bcrypt. Both resist special hardware better, and need a library in Java and a program for the script.

### 2. A session points to a key

The key is a hash of the token hash and the stored password. It changes with either, which ends the sessions. It takes the place of the token hash in `portal.session.token_sha256`; the column keeps its name, so that the previous release still works with the schema. Sessions from before the upgrade end.

### 3. Guessing is slowed down

After five wrong passwords in a row for a name, tries for it are refused with 429 for 30 seconds without a check. This is the same for names that do not exist. At most two passwords are checked at once, as each takes a noticeable part of a second. The limit is in memory.

A wrong password, an unknown name and a user without a password get the same answer after the same work.

## Risks / Trade-offs

- [Somebody can keep a user from signing in by failing on purpose] → The pause is short, sessions that exist go on, and the API token works.
- [A weak password] → The script warns below 12 characters and accepts it. The processes listen on the local machine only by default.
- [The previous release does not start with `password` in the users file] → The upgrade notes say to remove these lines before going back.
