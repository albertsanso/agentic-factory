# asf-operations-adapter-prometheus

The telemetry server.

## Contents

- `PrometheusTelemetry`: range queries, one series.

## Rules

- A failure that asking again can fix is `TelemetryUnavailable`, and otherwise `TelemetryRefused`. No message holds the address or the token.
