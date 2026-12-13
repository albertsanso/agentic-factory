# Agentic Factory: platform UI mockups

Eight screens of the platform console for the agentic software factory described in the technical overview. Exported 13 December 2026 from the design canvas "Agentic software factory: platform UI mockup".

All names, figures and dates are sample data, kept consistent across screens (project payments-core, work item WI-2391, requirement REQ-112, iteration 14).

## What is in this package

| Folder | Contents | Best for |
| --- | --- | --- |
| `screens` | One full-page PNG per screen at 1440 px wide, plus two extra interaction states | Visual review: layout, hierarchy, density, colour |
| `structure` | Accessibility tree of each screen as YAML: every heading, landmark, table row and cell, button, link, input and its value | Exact text, content inventory, accessibility and navigation analysis |
| `source` | The original design source of each screen (`.dc.html`) and the canvas index (`canvas.json`) | Styles, spacing, colours, component structure, interaction logic |
| `SCREENS.md` | A guide to every screen: purpose, regions, interactions, links and the use cases it supports | Start here |

To analyse the mockups with Claude, attach `SCREENS.md` together with the PNGs, and add the YAML or source files when you need exact text or styling.

## Notes

- The screenshots were rendered with the platform's own design runtime. Web fonts could not load there, so they show a system sans-serif instead of Inter and JetBrains Mono; layout and colours are otherwise as designed.
- The `.dc.html` files use the design canvas's component format (`{{holes}}`, `<sc-for>`, `<sc-if>` and a small `DCLogic` class). They are readable as HTML but need the canvas runtime to render.
- Known issue: on the Approvals screen, "Approve and sign" and "Request changes" do not change the screen's state in Play mode. Selecting another approval in the list does work.
