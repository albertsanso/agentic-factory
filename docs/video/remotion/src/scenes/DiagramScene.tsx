import mermaid from "mermaid";
import { useEffect, useMemo, useState } from "react";
import { continueRender, delayRender, useCurrentFrame } from "remotion";
import { opacityOf, revealAt } from "../reveal";
import { theme } from "../theme";
import type { Segment, Visual } from "../types";
import { Stage } from "./Stage";

mermaid.initialize({
  startOnLoad: false,
  theme: "base",
  securityLevel: "strict",
  fontFamily: theme.font,
  flowchart: { htmlLabels: true, curve: "basis", padding: 18, nodeSpacing: 60, rankSpacing: 70 },
  themeVariables: {
    fontFamily: theme.font,
    fontSize: "24px",
    background: theme.background,
    primaryColor: theme.panel,
    primaryTextColor: theme.text,
    primaryBorderColor: "#3a4a6b",
    lineColor: "#5c6b8a",
    clusterBkg: "rgba(255,255,255,0.03)",
    clusterBorder: theme.panelBorder,
    titleColor: theme.muted,
    edgeLabelBackground: theme.background,
  },
});

const NODE = /flowchart-([A-Za-z][A-Za-z0-9]*)-\d+$/;
const EDGE = /L[_-]([A-Za-z][A-Za-z0-9]*)[_-]([A-Za-z][A-Za-z0-9]*)[_-]\d+$/;

/**
 * Renders the Mermaid source once and marks every node with data-n, every edge and edge label with
 * data-a and data-b (its ends), and every subgraph with data-c, so that CSS can reveal them per frame.
 */
const useTaggedSvg = (id: string, source: string) => {
  const [svg, setSvg] = useState<string | null>(null);
  const [handle] = useState(() => delayRender(`mermaid ${id}`));
  useEffect(() => {
    mermaid
      .render(`m${id.replace(/[^A-Za-z0-9]/g, "")}`, source)
      .then(({ svg: raw }) => {
        // The HTML parser, not the XML one: Mermaid's HTML labels hold unclosed <br> tags.
        const doc = document.createElement("div");
        doc.innerHTML = raw;
        doc.querySelectorAll("g.node").forEach((g) => {
          const match = (g.getAttribute("id") ?? "").match(NODE);
          const name = g.getAttribute("data-id") ?? match?.[1];
          if (name) g.setAttribute("data-n", name);
        });
        doc.querySelectorAll("g.cluster").forEach((g) => {
          const name = (g.getAttribute("data-id") ?? g.getAttribute("id") ?? "").replace(/^.*?-?([A-Za-z0-9]+)$/, "$1");
          g.setAttribute("data-c", name);
        });
        doc.querySelectorAll("path, g.edgeLabel, g.label").forEach((el) => {
          const key = el.getAttribute("data-id") ?? el.getAttribute("id") ?? el.querySelector("[data-id]")?.getAttribute("data-id") ?? "";
          const match = key.match(EDGE);
          if (match && !el.closest("g.node")) {
            el.setAttribute("data-a", match[1]);
            el.setAttribute("data-b", match[2]);
          }
        });
        const root = doc.querySelector("svg");
        if (!root) throw new Error(`Mermaid returned no SVG for ${id}`);
        root.removeAttribute("style");
        root.setAttribute("width", "100%");
        root.setAttribute("height", "100%");
        setSvg(doc.innerHTML);
        continueRender(handle);
      })
      .catch((error) => {
        console.error(error);
        throw error;
      });
  }, [handle, id, source]);
  return svg;
};

export const DiagramScene = ({
  segment,
  visual,
}: {
  segment: Segment;
  visual: Extract<Visual, { type: "diagram" }>;
}) => {
  const frame = useCurrentFrame();
  const svg = useTaggedSvg(segment.id, visual.mermaid);
  const state = revealAt(segment, frame);
  const scope = `diagram-${segment.id}`;

  const names = useMemo(() => {
    if (!svg) return { nodes: [] as string[], edges: [] as [string, string][], clusters: [] as string[] };
    const nodes = [...svg.matchAll(/data-n="([^"]+)"/g)].map((m) => m[1]);
    const edges = [...svg.matchAll(/data-a="([^"]+)" data-b="([^"]+)"/g)].map((m) => [m[1], m[2]] as [string, string]);
    const clusters = [...svg.matchAll(/data-c="([^"]+)"/g)].map((m) => m[1]);
    return { nodes: [...new Set(nodes)], edges, clusters: [...new Set(clusters)] };
  }, [svg]);

  const css = useMemo(() => {
    const hidden = 0.06;
    const rules: string[] = [`#${scope} svg { max-width: 100%; max-height: 100%; }`];
    for (const node of [...names.nodes, ...names.clusters]) {
      const attr = names.nodes.includes(node) ? "data-n" : "data-c";
      const cluster = attr === "data-c";
      const opacity = cluster && !state.shownAt.has(node) && state.progressive ? 0.35 : opacityOf(state, node, frame, 12, hidden);
      rules.push(`#${scope} [${attr}="${node}"] { opacity: ${opacity}; }`);
      if (state.focus.has(node)) {
        rules.push(
          `#${scope} [${attr}="${node}"] > rect, #${scope} [${attr}="${node}"] > polygon, #${scope} [${attr}="${node}"] > circle, #${scope} [${attr}="${node}"] > path, #${scope} [${attr}="${node}"] .basic { stroke: ${theme.accent} !important; stroke-width: 4px !important; fill: #173836 !important; }`,
        );
      }
    }
    for (const [a, b] of names.edges) {
      const opacity = Math.min(opacityOf(state, a, frame, 12, hidden), opacityOf(state, b, frame, 12, hidden));
      const lit = state.focus.has(a) && state.focus.has(b);
      rules.push(`#${scope} [data-a="${a}"][data-b="${b}"] { opacity: ${opacity}; }`);
      if (lit) {
        rules.push(
          `#${scope} path[data-a="${a}"][data-b="${b}"] { stroke: ${theme.accent} !important; stroke-width: 4px !important; }`,
        );
      }
    }
    return rules.join("\n");
  }, [names, scope, state, frame]);

  return (
    <Stage style={{ display: "flex", flexDirection: "column" }}>
      <style>{css}</style>
      <div
        id={scope}
        style={{ flex: 1, minHeight: 0, display: "flex", alignItems: "center", justifyContent: "center" }}
        dangerouslySetInnerHTML={svg ? { __html: svg } : undefined}
      />
      {visual.caption ? <div style={{ fontSize: 26, color: theme.muted, textAlign: "center" }}>{visual.caption}</div> : null}
    </Stage>
  );
};
