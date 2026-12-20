# Tasks

Read the `AGENTS.md` of each module before changing it, and update that file in the same task.

## 1. Draining workers

- [ ] 1.1 Let `WorkerPool` stop claiming and wait for its runs, up to `asf.worker.shutdown-limit` (`ASF_WORKER_SHUTDOWN_LIMIT`, `1h`), and raise `spring.lifecycle.timeout-per-shutdown-phase` above it; verify with unit tests that an idle pool ends at once, that a run that ends in time is reported, that one beyond the limit is interrupted and not reported, and that nothing is claimed after the stop. A limit that is not above zero stops the start
- [ ] 1.2 Add a test to `DeliveryIT` that sends SIGTERM to the only worker during a run; verify that the run succeeds with its first attempt, that the process then ends, and that a new worker performs the next stage. Document the variable in `README.md`

## 2. Images and Compose

- [ ] 2.1 Add `deploy/Containerfile` and a script that builds the five images from the packaged jars; verify that each image starts, runs without root and stops on SIGTERM, and that the execution image has Git, `tar` and the container command line
- [ ] 2.2 Add `deploy/compose.yaml` with PostgreSQL, the five processes, health checks, restart policies, a stop grace period for the workers above their limit, and a volume for the database; verify that all processes become ready, also with three workers
- [ ] 2.3 Mount to each service only its own secrets and configuration; verify with rootless Podman and with Docker that every process can read its files, and that a missing key stops the process with a message that names it
- [ ] 2.4 Give the execution process the container socket and the directories of local repositories; verify that an intent on a local repository is delivered, and that a sandbox survives a restart of the execution container
- [ ] 2.5 Add the networks of the design; verify from a worker container that the database, execution and the internet cannot be reached, and from the host that only the API is published, on the local machine
- [ ] 2.6 Describe installation, scaling, secrets, the meaning of the container socket and access from other machines in `README.md`; verify by following it on a clean checkout

## 3. Upgrades

- [ ] 3.1 Add `deploy/upgrade.sh` as designed; verify by hand that it replaces all processes, and that it returns to the old release with an error when a workflow stays open
- [ ] 3.2 Add `UpgradeIT` in a Maven profile of its own; verify that work under way and queued work finish with their first attempts, that a killed control plane is started again and completes its workflow, and that the separation of secrets and networks holds
- [ ] 3.3 Run `UpgradeIT` nightly in a CI workflow with Docker; verify with a manual start of that workflow
- [ ] 3.4 Put the procedure at the start of the upgrade section of `README.md`, and correct the advice on executor IDs in `docs/requirements/project-structure-and-modules.md`; verify that both describe what `upgrade.sh` does

## 4. Integration

- [ ] 4.1 Run `./mvnw clean verify -Precovery` and the profile of `UpgradeIT`; verify that both pass
- [ ] 4.2 **(owner)** Run the deployment with rootless Podman and real credentials for one intent, and upgrade it meanwhile; verify that the work finishes with its first attempts, and note how long the runs took, to check the limit of one hour
