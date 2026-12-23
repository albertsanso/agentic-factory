import { ApiProblem } from '../api/client';
import { reveal } from './text';
import styles from './ui.module.css';

/** What went wrong with a call, in the words of the API. */
export function Problem({ error, doing }: { error: Error | null; doing?: string }) {
  return error === null ? null : (
    <p role="alert" className={styles.problem}>
      {doing !== undefined && <strong>{doing} </strong>}
      {error instanceof ApiProblem && error.status === 401
        ? 'Your session has ended. Sign in again, and then repeat this.'
        : reveal(error.message)}
    </p>
  );
}
