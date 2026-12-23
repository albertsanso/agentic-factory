/**
 * Characters that change how text is read without being seen themselves: control characters except tab and line
 * break, format characters (direction, zero width, tags, soft hyphen), the separators of lines and paragraphs, fillers
 * that look like nothing, and variation selectors except the one that emoji use.
 */
const INVISIBLE =
  // eslint-disable-next-line no-control-regex, no-misleading-character-class -- they are what is looked for
  /[\u0000-\u0008\u000b-\u001f\u007f-\u009f\u2028\u2029\u115f\u1160\u3164\uffa0\ufe00-\ufe0e\u{e0100}-\u{e01ef}\p{Cf}]/gu;

/** As {@link INVISIBLE}, without its state. */
export function hasInvisible(text: string): boolean {
  return text.search(INVISIBLE) >= 0;
}

export function nameOf(character: string): string {
  return character === '\r'
    ? '␍'
    : `[U+${(character.codePointAt(0) ?? 0).toString(16).toUpperCase().padStart(4, '0')}]`;
}

/** Replaces each of them by a visible mark, such as {@code [U+202E]}. */
export function reveal(text: string): string {
  return text.replace(INVISIBLE, nameOf);
}

/** The text in pieces: every second one is an invisible character. */
export function pieces(text: string): string[] {
  const found: string[] = [];
  let end = 0;
  for (const match of text.matchAll(INVISIBLE)) {
    found.push(text.slice(end, match.index), match[0]);
    end = match.index + match[0].length;
  }
  found.push(text.slice(end));
  return found;
}

/** The first line, as a title. */
export function firstLine(text: string): string {
  return text.trim().split(/\r?\n/, 1)[0]?.trim() ?? '';
}
