// The shape of build/<episode>/public/timeline.json, written by tools/assemble.py.
// Frames in a segment's turns are relative to the segment; a segment's `from` is absolute.

export type Caption = { from: number; duration: number; text: string };

export type Turn = {
  from: number;
  duration: number;
  speaker: "A" | "B";
  name: string;
  audio: string;
  show: string[];
  focus: string[];
  highlight: number[];
  captions: Caption[];
};

export type Excerpt = {
  file: string;
  commit: string;
  first: number;
  last: number;
  language: string;
  lines: string[];
};

export type Visual =
  | { type: "title"; title?: string; subtitle?: string; kicker?: string }
  | { type: "card"; heading: string; bullets: { id: string; term?: string; text: string }[] }
  | { type: "diagram"; src: string; mermaid: string; caption?: string }
  | { type: "code"; file: string; lines: string; excerpt: Excerpt; caption?: string }
  | {
      type: "timeline";
      highlight?: string[];
      items: { id: string; date: string; label: string }[];
    };

export type Segment = {
  id: string;
  title?: string;
  from: number;
  duration: number;
  visual: Visual;
  turns: Turn[];
};

export type Timeline = {
  episode: string;
  title: string;
  subtitle: string;
  commit: string;
  fps: number;
  width: number;
  height: number;
  totalFrames: number;
  hosts: Record<"A" | "B", { name: string }>;
  segments: Segment[];
};
