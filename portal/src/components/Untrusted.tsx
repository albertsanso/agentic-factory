import { nameOf, pieces } from './text';
import styles from './Untrusted.module.css';

/**
 * Text that an agent, a repository or another person wrote: never read as markup, and with marks in place of
 * characters that cannot be seen.
 */
export function Untrusted({ text }: { text: string }) {
  return pieces(text).map((piece, index) =>
    index % 2 === 0 ? (
      piece
    ) : (
      <mark key={index} className={styles.mark} title="A character that cannot be seen">
        {nameOf(piece)}
      </mark>
    ),
  );
}

/** Longer text with its line breaks, naming the agent whose words they are, if it was one. */
export function Words({ text, agent }: { text: string; agent?: string | null }) {
  return (
    <figure className={styles.figure}>
      {agent != null && <figcaption className={styles.source}>In the words of the agent “{agent}”</figcaption>}
      <div className={agent != null ? styles.agent : styles.plain}>
        {text.trim() === '' ? <em>Nothing was written.</em> : <Untrusted text={text.trim()} />}
      </div>
    </figure>
  );
}

/** Links only to where the factory itself points, and only over https. Anything else is shown as text. */
export function OutsideLink({ url, children }: { url: string; children: React.ReactNode }) {
  return url.startsWith('https://') ? (
    <a href={url} rel="noreferrer noopener" target="_blank">
      {children}
    </a>
  ) : (
    <span>
      {children} (<Untrusted text={url} />)
    </span>
  );
}
