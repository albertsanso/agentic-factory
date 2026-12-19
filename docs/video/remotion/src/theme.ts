export const theme = {
  background: "#0e131d",
  panel: "#161d2b",
  panelBorder: "#26314a",
  text: "#e8ecf4",
  muted: "#8a96ad",
  faint: "#4b5670",
  accent: "#4fd1c5", // host A, focus
  accentB: "#f6ad55", // host B
  highlight: "rgba(79, 209, 197, 0.16)",
  font: 'Inter, "DejaVu Sans", "Liberation Sans", Arial, sans-serif',
  mono: '"JetBrains Mono", "DejaVu Sans Mono", "Liberation Mono", monospace',
} as const;

export const speakerColor = (speaker: "A" | "B") => (speaker === "A" ? theme.accent : theme.accentB);
