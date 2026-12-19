import { AbsoluteFill, interpolate, useCurrentFrame } from "remotion";
import { theme } from "../theme";
import type { Segment, Timeline, Visual } from "../types";

export const TitleScene = ({
  segment,
  visual,
  timeline,
}: {
  segment: Segment;
  visual: Extract<Visual, { type: "title" }>;
  timeline: Timeline;
}) => {
  const frame = useCurrentFrame();
  const rise = interpolate(frame, [0, 24], [30, 0], { extrapolateRight: "clamp" });
  const fade = interpolate(frame, [0, 24], [0, 1], { extrapolateRight: "clamp" });
  const talking = segment.turns.length > 0;
  return (
    <AbsoluteFill
      style={{
        justifyContent: "center",
        padding: "0 160px",
        paddingBottom: talking ? 180 : 0,
        background: `radial-gradient(circle at 80% 20%, #1b2a3f 0%, ${theme.background} 60%)`,
      }}
    >
      <div style={{ transform: `translateY(${rise}px)`, opacity: fade }}>
        <div style={{ color: theme.accent, fontSize: 30, letterSpacing: 4, textTransform: "uppercase" }}>
          {visual.kicker ?? "Building an agentic software factory"}
        </div>
        <div style={{ fontSize: 96, fontWeight: 700, lineHeight: 1.1, marginTop: 24 }}>
          {visual.title ?? timeline.title}
        </div>
        <div style={{ fontSize: 40, color: theme.muted, marginTop: 28 }}>{visual.subtitle ?? timeline.subtitle}</div>
      </div>
    </AbsoluteFill>
  );
};
