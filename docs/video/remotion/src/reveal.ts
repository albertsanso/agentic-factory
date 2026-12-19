import type { Segment } from "./types";

export type RevealState = {
  /** Every id that has been shown so far, with the frame (in the segment) it was first shown. */
  shownAt: Map<string, number>;
  /** False when no turn of the segment shows anything: then everything is visible from the start. */
  progressive: boolean;
  focus: Set<string>;
  highlight: Set<number>;
  currentTurn: number;
};

/** What a segment shows at a frame relative to its start: the sum of `show` so far, and the current turn's focus. */
export const revealAt = (segment: Segment, frame: number): RevealState => {
  const shownAt = new Map<string, number>();
  const progressive = segment.turns.some((turn) => turn.show.length > 0);
  let currentTurn = -1;
  segment.turns.forEach((turn, index) => {
    if (turn.from <= frame) {
      currentTurn = index;
      turn.show.forEach((id) => {
        if (!shownAt.has(id)) shownAt.set(id, turn.from);
      });
    }
  });
  const turn = segment.turns[currentTurn];
  return {
    shownAt,
    progressive,
    focus: new Set(turn?.focus ?? []),
    highlight: new Set(turn?.highlight ?? []),
    currentTurn,
  };
};

/** 0 before an id is shown, fading to 1 over `fade` frames once it is. */
export const opacityOf = (state: RevealState, id: string, frame: number, fade = 12, hidden = 0): number => {
  if (!state.progressive) return 1;
  const at = state.shownAt.get(id);
  if (at === undefined) return hidden;
  return hidden + (1 - hidden) * Math.min(1, Math.max(0, (frame - at) / fade));
};
