import { useCurrentFrame } from "remotion";
import { speakerColor, theme } from "./theme";
import type { Segment, Timeline } from "./types";

/** The two hosts, the one speaking lit, and the caption line of the moment. */
export const Captions = ({ segment, timeline }: { segment: Segment; timeline: Timeline }) => {
  const frame = useCurrentFrame();
  const turn = segment.turns.find((t) => t.from <= frame && frame < t.from + t.duration);
  const line = turn?.captions.find((c) => c.from <= frame - turn.from && frame - turn.from < c.from + c.duration);
  if (segment.visual.type === "title" && !turn) return null;

  return (
    <div
      style={{
        position: "absolute",
        left: 64,
        right: 64,
        bottom: 40,
        height: 132,
        display: "flex",
        alignItems: "center",
        gap: 36,
      }}
    >
      <div style={{ display: "flex", flexDirection: "column", gap: 10, width: 150 }}>
        {(["A", "B"] as const).map((host) => {
          const speaking = turn?.speaker === host;
          const level = speaking ? 0.55 + 0.45 * Math.abs(Math.sin((frame - (turn?.from ?? 0)) / 3.1)) : 0;
          return (
            <div key={host} style={{ display: "flex", alignItems: "center", gap: 12 }}>
              <div
                style={{
                  width: 14,
                  height: 14,
                  borderRadius: 7,
                  background: speaking ? speakerColor(host) : theme.faint,
                  boxShadow: speaking ? `0 0 ${8 + 14 * level}px ${speakerColor(host)}` : "none",
                }}
              />
              <span style={{ fontSize: 26, color: speaking ? speakerColor(host) : theme.faint, fontWeight: 600 }}>
                {timeline.hosts[host].name}
              </span>
            </div>
          );
        })}
      </div>
      <div
        style={{
          flex: 1,
          fontSize: 36,
          lineHeight: 1.35,
          color: theme.text,
          background: "rgba(14, 19, 29, 0.88)",
          borderLeft: `4px solid ${turn ? speakerColor(turn.speaker) : theme.faint}`,
          padding: "14px 28px",
          minHeight: 64,
        }}
      >
        {line?.text ?? ""}
      </div>
    </div>
  );
};
