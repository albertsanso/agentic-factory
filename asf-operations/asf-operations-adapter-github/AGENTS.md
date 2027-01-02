# asf-operations-adapter-github

Actions on production.

## Contents

- `GitHubProductionWorkflows`: the port `ProductionWorkflows` as a `workflow_dispatch`, with a token that has `actions: write` alone.

## Rules

- The token is asked for before anything is stored. Once the request is sent, only a clear refusal is `WorkflowRefused`; everything else is `WorkflowOutcomeUnknown`, and nothing repeats the request. No message holds the token.
