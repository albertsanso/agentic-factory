import { AbsoluteFill, Html5Audio, Sequence, interpolate, staticFile, useCurrentFrame } from "remotion";
import { Captions } from "./Captions";
import { CardScene } from "./scenes/CardScene";
import { CodeScene } from "./scenes/CodeScene";
import { DiagramScene } from "./scenes/DiagramScene";
import { TimelineScene } from "./scenes/TimelineScene";
import { TitleScene } from "./scenes/TitleScene";
import { theme } from "./theme";
import type { Segment, Timeline } from "./types";

export type EpisodeProps = { timeline: Timeline | null };

const Scene = ({ segment, timeline }: { segment: Segment; timeline: Timeline }) => {
  const visual = segment.visual;
  switch (visual.type) {
    case "title":
      return <TitleScene segment={segment} visual={visual} timeline={timeline} />;
    case "card":
      return <CardScene segment={segment} visual={visual} />;
    case "diagram":
      return <DiagramScene segment={segment} visual={visual} />;
    case "code":
      return <CodeScene segment={segment} visual={visual} />;
    case "timeline":
      return <TimelineScene segment={segment} visual={visual} />;
  }
};

const Frame = ({ segment, timeline }: { segment: Segment; timeline: Timeline }) => {
  const frame = useCurrentFrame();
  const opacity = interpolate(frame, [0, 10, segment.duration - 8, segment.duration], [0, 1, 1, 0], {
    extrapolateLeft: "clamp",
    extrapolateRight: "clamp",
  });
  return (
    <AbsoluteFill style={{ opacity }}>
      {segment.visual.type !== "title" && (
        <div
          style={{
            position: "absolute",
            top: 36,
            left: 64,
            right: 64,
            display: "flex",
            justifyContent: "space-between",
            color: theme.muted,
            fontSize: 26,
          }}
        >
          <span style={{ color: theme.text, fontWeight: 600 }}>{segment.title ?? ""}</span>
          <span>{timeline.title}</span>
        </div>
      )}
      <Scene segment={segment} timeline={timeline} />
      <Captions segment={segment} timeline={timeline} />
    </AbsoluteFill>
  );
};

export const Episode = ({ timeline }: EpisodeProps) => {
  if (!timeline) return <AbsoluteFill style={{ background: theme.background }} />;
  return (
    <AbsoluteFill style={{ background: theme.background, fontFamily: theme.font, color: theme.text }}>
      {timeline.segments.map((segment) => (
        <Sequence key={segment.id} from={segment.from} durationInFrames={segment.duration} name={segment.id}>
          <Frame segment={segment} timeline={timeline} />
          {segment.turns.map((turn, index) => (
            <Sequence key={index} from={turn.from} durationInFrames={turn.duration} name={`${turn.name} ${index}`}>
              <Html5Audio src={staticFile(turn.audio)} />
            </Sequence>
          ))}
        </Sequence>
      ))}
    </AbsoluteFill>
  );
};
