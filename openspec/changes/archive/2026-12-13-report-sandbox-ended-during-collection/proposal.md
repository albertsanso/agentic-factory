# Proposal

## Why

`SandboxService.changes` first looks up the sandbox and then runs Git in it. If the sandbox ends in between, for example because its lifetime is over, the call fails with an error although the answer is that there is nothing left to collect. `SandboxIT.endsByItselfAfterItsLifetime` hits this and fails most runs on the development machine.

If Git fails inside an ending sandbox, the error says that the changes were rejected. The control plane then records the run as failed for good, instead of letting another attempt start over.

## What Changes

- Report a sandbox that ends while its changes are being collected like one that had already ended.

## Capabilities

### New Capabilities

- `sandbox-lifecycle`: what callers are told about a sandbox that has ended

### Modified Capabilities

None.

## Impact

- **Affected:** `SandboxService.changes` and its unit test.
- **Related:** `clean-up-abandoned-sandboxes` adds requirements to the same new capability.
- **Not covered:** removing a sandbox at the moment it ends by itself.
- **Roadmap phase:** 1
- **Depends on:** nothing
