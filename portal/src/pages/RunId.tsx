import { Link } from 'react-router';
import ui from '../components/ui.module.css';

/** The ID of a run, which leads to its trace for those who may follow it. */
export function RunId({ id, link }: { id: string; link: boolean }) {
  return link ? (
    <Link to={`/runs/${id}`} className={ui.code}>
      {id}
    </Link>
  ) : (
    <span className={ui.code}>{id}</span>
  );
}
