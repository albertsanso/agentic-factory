# asf-preview-adapter-web

The pages under the address of a preview.

## Contents

- `PreviewFilter`: everything on the port of previews: `GET /.asf-preview/enter?ticket=` trades a ticket for the cookie `asf_preview` (`__Host-asf_preview` with https), and every other request is checked and passed to the application
- `PreviewHeaders`: what passes each way, and the policy that is added
- `PreviewHosts`: which work item a host names

## Rules

- A request on the port of previews never reaches the API or the portal, and one on another port never reaches this.
- Only the server library reads HTTP of the browser. What goes to the application is built anew from its parts.
- Every refusal is the same page, byte for byte: an address reveals nothing. Only somebody with a visit and access learns that a preview is starting, failed or ended.
- No cookie of the factory reaches an application, and it sets none named like one; `Domain` is taken from its cookies. Answers are `no-store`, service workers and protocol upgrades are refused, and the first answer of each version clears the browser's cache and storage.
- No database connection is held while an answer streams.
- The adapter keeps no state, so it can move to a process of its own.

## Dependencies

- Uses: `asf-platform-kernel`, `asf-preview-core`, `asf-execution-api`, `commons-core`
- Used by: `asf-control-plane-runtime` (`PreviewConnector` opens the port)

## Tests

No tests of its own. Covered by `PreviewPagesTest` (`asf-control-plane-runtime`), and in a browser by `PortalIT`.
