import { Link } from 'react-router';
import { PageHeader } from '../shell/Page';

export function NotFound() {
  return (
    <>
      <PageHeader title="There is no such page" />
      <p>
        Go to the <Link to="/work-items">work items</Link>.
      </p>
    </>
  );
}
