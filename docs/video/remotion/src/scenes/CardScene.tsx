import { useCurrentFrame } from "remotion";
import { opacityOf, revealAt } from "../reveal";
import { theme } from "../theme";
import type { Segment, Visual } from "../types";
import { Stage } from "./Stage";

/** A heading and a list; turns reveal items with `show` and stress them with `focus`. */
export const CardScene = ({ segment, visual }: { segment: Segment; visual: Extract<Visual, { type: "card" }> }) => {
  const frame = useCurrentFrame();
  const state = revealAt(segment, frame);
  const glossary = visual.bullets.some((b) => b.term);
  return (
    <Stage style={{ display: "flex", flexDirection: "column", justifyContent: "center", padding: "0 80px" }}>
      <div style={{ fontSize: 56, fontWeight: 700, marginBottom: 44 }}>{visual.heading}</div>
      <div style={{ display: "flex", flexDirection: "column", gap: glossary ? 18 : 26 }}>
        {visual.bullets.map((bullet) => {
          const focused = state.focus.has(bullet.id);
          return (
            <div
              key={bullet.id}
              style={{
                opacity: opacityOf(state, bullet.id, frame),
                display: "flex",
                gap: 28,
                fontSize: glossary ? 34 : 40,
                lineHeight: 1.3,
                padding: "10px 20px",
                borderLeft: `5px solid ${focused ? theme.accent : theme.panelBorder}`,
                background: focused ? theme.highlight : "transparent",
              }}
            >
              {bullet.term ? (
                <span style={{ width: 260, flexShrink: 0, color: theme.accent, fontWeight: 700 }}>{bullet.term}</span>
              ) : null}
              <span style={{ color: focused || !state.progressive ? theme.text : theme.text }}>{bullet.text}</span>
            </div>
          );
        })}
      </div>
    </Stage>
  );
};
