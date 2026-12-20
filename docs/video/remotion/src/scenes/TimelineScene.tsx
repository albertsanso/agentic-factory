import { interpolate, useCurrentFrame } from "remotion";
import { revealAt } from "../reveal";
import { theme } from "../theme";
import type { Segment, Visual } from "../types";
import { Stage } from "./Stage";

/** The archived OpenSpec changes by day, from the first slice on. */
export const TimelineScene = ({
  segment,
  visual,
}: {
  segment: Segment;
  visual: Extract<Visual, { type: "timeline" }>;
}) => {
  const frame = useCurrentFrame();
  const state = revealAt(segment, frame);
  const days = [...new Set(visual.items.map((item) => item.date))].sort();
  const stressed = new Set([...(visual.highlight ?? []), ...state.focus]);
  let order = 0;
  return (
    <Stage style={{ display: "flex", gap: 18 }}>
      {days.map((day) => (
        <div key={day} style={{ flex: 1, display: "flex", flexDirection: "column", gap: 12 }}>
          <div style={{ fontSize: 28, color: theme.muted, fontWeight: 600, borderBottom: `2px solid ${theme.panelBorder}`, paddingBottom: 8 }}>
            {new Date(`${day}T12:00:00Z`).toLocaleDateString("en-GB", { day: "numeric", month: "short" })}
          </div>
          {visual.items
            .filter((item) => item.date === day)
            .map((item) => {
              const delay = order++ * 3;
              const appear = interpolate(frame, [delay, delay + 12], [0, 1], {
                extrapolateLeft: "clamp",
                extrapolateRight: "clamp",
              });
              const lit = stressed.has(item.id);
              return (
                <div
                  key={item.id}
                  style={{
                    opacity: appear * (stressed.size && !lit ? 0.5 : 1),
                    transform: `translateY(${(1 - appear) * 16}px) scale(${lit ? 1.04 : 1})`,
                    background: lit ? theme.highlight : theme.panel,
                    border: `2px solid ${lit ? theme.accent : theme.panelBorder}`,
                    borderRadius: 10,
                    padding: "12px 14px",
                    fontSize: 22,
                    lineHeight: 1.25,
                    color: lit ? theme.text : theme.muted,
                  }}
                >
                  {item.label}
                </div>
              );
            })}
        </div>
      ))}
    </Stage>
  );
};
