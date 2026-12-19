import { Composition, staticFile } from "remotion";
import { Episode, type EpisodeProps } from "./Episode";
import type { Timeline } from "./types";

// Duration, size and content come from timeline.json in the public dir (the episode's build folder).
export const RemotionRoot = () => (
  <Composition
    id="Episode"
    component={Episode}
    width={1920}
    height={1080}
    fps={30}
    durationInFrames={30}
    defaultProps={{ timeline: null } as EpisodeProps}
    calculateMetadata={async () => {
      const response = await fetch(staticFile("timeline.json"));
      if (!response.ok) {
        throw new Error("timeline.json not found: run `make -C docs/video assemble EP=...` and pass --public-dir");
      }
      const timeline: Timeline = await response.json();
      return {
        durationInFrames: timeline.totalFrames,
        fps: timeline.fps,
        width: timeline.width,
        height: timeline.height,
        props: { timeline },
      };
    }}
  />
);
