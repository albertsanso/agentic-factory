import { Fragment } from "react";
import { interpolate, useCurrentFrame } from "remotion";
import { revealAt } from "../reveal";
import { theme } from "../theme";
import type { Segment, Visual } from "../types";
import { Stage } from "./Stage";

const KEYWORDS = new Set(
  ("abstract boolean break case catch class continue default do else enum extends final finally for if implements " +
    "import instanceof int interface long new package private protected public record return sealed static super " +
    "switch this throw throws try var void while yield true false null").split(" "),
);

type Token = { text: string; color: string };

/** A small Java-ish highlighter: enough for excerpts on screen, no dependency. */
const tokenize = (line: string, inComment: boolean): { tokens: Token[]; inComment: boolean } => {
  const trimmed = line.trimStart();
  if (inComment || trimmed.startsWith("/*") || trimmed.startsWith("* ") || trimmed === "*" || trimmed.startsWith("*/")) {
    return { tokens: [{ text: line, color: "#7f8ca3" }], inComment: !line.includes("*/") };
  }
  const tokens: Token[] = [];
  const pattern = /(\/\/.*$)|("(?:[^"\\]|\\.)*")|(@\w+)|(\b[A-Za-z_]\w*\b)|(\d+)|(\s+)|(.)/g;
  for (const m of line.matchAll(pattern)) {
    const [text, comment, string, annotation, word, number] = m;
    let color: string = theme.text;
    if (comment) color = "#7f8ca3";
    else if (string) color = "#a3d977";
    else if (annotation) color = "#f6ad55";
    else if (word && KEYWORDS.has(word)) color = "#c792ea";
    else if (word && /^[A-Z][A-Z0-9_]+$/.test(word)) color = "#f78c6c";
    else if (word && /^[A-Z]/.test(word)) color = "#82aaff";
    else if (number) color = "#f78c6c";
    tokens.push({ text, color });
  }
  return { tokens, inComment: false };
};

/** "module / File.java" for a Java source: the full path of a deep package does not fit on one line. */
const shortPath = (file: string) => file.replace(/^(?:.*\/)?([^/]+)\/src\/(?:main|test)\/java\/.*\/([^/]+)$/, "$1 / $2");

export const CodeScene = ({ segment, visual }: { segment: Segment; visual: Extract<Visual, { type: "code" }> }) => {
  const frame = useCurrentFrame();
  const state = revealAt(segment, frame);
  const { excerpt } = visual;
  // The panel has about 680px for lines at a line height of 1.5, and 1660px for the widest one, at 0.602em a character.
  const widest = Math.max(...excerpt.lines.map((line) => line.length));
  const fontSize = Math.min(30, Math.floor(680 / (excerpt.lines.length * 1.5)), Math.floor(1660 / (widest * 0.602)));
  const anyHighlight = state.highlight.size > 0;
  let inComment = false;
  return (
    <Stage style={{ display: "flex", flexDirection: "column" }}>
      <div style={{ display: "flex", justifyContent: "space-between", fontSize: 24, color: theme.muted, marginBottom: 14 }}>
        <span style={{ fontFamily: theme.mono }}>{shortPath(excerpt.file)}</span>
        <span style={{ fontFamily: theme.mono }}>
          lines {excerpt.first}-{excerpt.last} @ {excerpt.commit.slice(0, 9)}
        </span>
      </div>
      <div
        style={{
          flex: 1,
          background: theme.panel,
          border: `1px solid ${theme.panelBorder}`,
          borderRadius: 12,
          padding: "22px 0",
          fontFamily: theme.mono,
          fontSize,
          lineHeight: 1.5,
          overflow: "hidden",
          display: "flex",
          flexDirection: "column",
          justifyContent: "center",
        }}
      >
        {excerpt.lines.map((line, i) => {
          const number = excerpt.first + i;
          const lit = state.highlight.has(number);
          const result = tokenize(line, inComment);
          inComment = result.inComment;
          const appear = interpolate(frame, [i * 1.5, i * 1.5 + 10], [0, 1], {
            extrapolateLeft: "clamp",
            extrapolateRight: "clamp",
          });
          return (
            <div
              key={number}
              style={{
                display: "flex",
                whiteSpace: "pre",
                background: lit ? theme.highlight : "transparent",
                borderLeft: `5px solid ${lit ? theme.accent : "transparent"}`,
                opacity: appear * (anyHighlight && !lit ? 0.45 : 1),
              }}
            >
              <span style={{ width: 90, textAlign: "right", paddingRight: 28, color: theme.faint }}>{number}</span>
              <span>
                {result.tokens.map((token, j) => (
                  <Fragment key={j}>
                    <span style={{ color: token.color }}>{token.text}</span>
                  </Fragment>
                ))}
              </span>
            </div>
          );
        })}
      </div>
      {visual.caption ? <div style={{ fontSize: 26, color: theme.muted, marginTop: 12 }}>{visual.caption}</div> : null}
    </Stage>
  );
};
