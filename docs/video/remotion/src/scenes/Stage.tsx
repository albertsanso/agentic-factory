import type { CSSProperties, ReactNode } from "react";

/** The area between the header and the captions, where every scene draws. */
export const Stage = ({ children, style }: { children: ReactNode; style?: CSSProperties }) => (
  <div style={{ position: "absolute", top: 100, left: 64, right: 64, bottom: 196, ...style }}>{children}</div>
);
