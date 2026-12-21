# asf-architecture-tests

ArchUnit rules on where types live and what may use them, over the classes of every module. All are unit tests, and there is no list of tolerated violations.

```bash
./mvnw clean test -pl asf-architecture-tests -am
```

## Contents

- `Modules`: follows `<modules>` from the root POM, takes the role of each module from the suffix of its name and imports its `target/classes`; a module with `src/main/java` and no compiled classes fails with its name. So a new module is covered without being listed here
- `ArchitectureRules`: the rules, one method each, with a reason that names the section of the root `AGENTS.md` they come from
- `ArchitectureTest`: applies each rule to the modules of its role
- `RulesTest`: shows that each rule reports a violation; the classes in `dev.asf.sample` break them on purpose

## Rules

- A rule is not added without a sample that breaks it: a wrong package pattern passes for the wrong reason.
- The POM depends, in test scope, on the runtimes and on every module that they do not reach, which orders the build. Add a new module that no runtime depends on.
