# Proposal

## Why

The only interface is REST, and agents' reports have to be read from the database with SQL.

## What Changes

- Show work items, reports, changes and cost in a web portal.
- Let people submit intents, answer questions and decide at gates there.

## Capabilities

### New Capabilities

- `web-portal`: web interface for requesters, reviewers and operators

### Modified Capabilities

None.

## Impact

- **Affected:** A separate client with its own toolchain; `*-rest-api` need endpoints for reports. An IDE plugin is out of scope.
- **Roadmap phase:** 3
- **Depends on:** `authenticate-services`, `add-risk-gates`
