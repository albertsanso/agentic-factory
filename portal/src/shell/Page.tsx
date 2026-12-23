import { useEffect, useRef } from 'react';
import { useNavigationType } from 'react-router';
import ui from '../components/ui.module.css';

/** The title of a page. After a move inside the portal the focus goes to it, as it does when a browser loads a page. */
export function PageHeader({
  title,
  name,
  above,
  below,
  children,
}: {
  title: string;
  /** What stands in the heading, if that is more than the title. */
  name?: React.ReactNode;
  above?: React.ReactNode;
  below?: React.ReactNode;
  children?: React.ReactNode;
}) {
  const heading = useRef<HTMLHeadingElement>(null);
  const moved = useNavigationType() !== 'POP';
  useEffect(() => {
    document.title = `${title} · Agentic Factory`;
  }, [title]);
  useEffect(() => {
    if (moved) {
      heading.current?.focus();
    }
    // Only when the page opens.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);
  return (
    <header className={ui.header}>
      <div>
        {above !== undefined && <p className={ui.above}>{above}</p>}
        <h1 ref={heading} tabIndex={-1}>
          {name ?? title}
        </h1>
        {below}
      </div>
      {children}
    </header>
  );
}
