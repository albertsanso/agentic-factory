import { MergeSample } from './pages/MergeSample';
import { type QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { type createBrowserRouter, RouterProvider, type RouteObject } from 'react-router';
import { AgentCompare } from './pages/AgentCompare';
import { AgentRolePage } from './pages/AgentRole';
import { CampaignPage } from './pages/Campaign';
import { NewCampaign } from './pages/CampaignForm';
import { Campaigns } from './pages/Campaigns';
import { Agents } from './pages/Agents';
import { NewAgentVersion } from './pages/NewAgentVersion';
import { Approval } from './pages/Approval';
import { Approvals } from './pages/Approvals';
import { Dashboard } from './pages/Dashboard';
import { Figures } from './pages/Figures';
import { IncidentPage } from './pages/Incident';
import { Incidents } from './pages/Incidents';
import { NewIntent } from './pages/NewIntent';
import { NotFound } from './pages/NotFound';
import { ProjectPage, Projects } from './pages/Projects';
import { ProjectChange } from './pages/ProjectChange';
import { ProjectSetup } from './pages/ProjectSetup';
import { ReleasePage } from './pages/Release';
import { Releases } from './pages/Releases';
import { RunDetail } from './pages/Run';
import { Runs } from './pages/Runs';
import { Backlog } from './pages/Backlog';
import { RequirementPage } from './pages/Requirement';
import { NewRequirement, NewVersion } from './pages/RequirementForm';
import { SplitRequirement } from './pages/SplitRequirement';
import { IterationPage } from './pages/Iteration';
import { Iterations } from './pages/Iterations';
import { WorkItemPage } from './pages/WorkItem';
import { WorkItems } from './pages/WorkItems';
import { WorkflowDraftPage } from './pages/WorkflowDraft';
import { Workflows, WorkflowVersionPage } from './pages/Workflows';
import { Login } from './shell/Login';
import { Shell } from './shell/Shell';

export const routes: RouteObject[] = [
  { path: '/login', element: <Login /> },
  {
    element: <Shell />,
    children: [
      { path: '/', element: <Dashboard /> },
      { path: '/figures', element: <Figures /> },
      { path: '/work-items', element: <WorkItems /> },
      { path: '/work-items/:id', element: <WorkItemPage /> },
      { path: '/work-items/:id/merge-sample', element: <MergeSample /> },
      { path: '/incidents', element: <Incidents /> },
      { path: '/incidents/:id', element: <IncidentPage /> },
      { path: '/runs', element: <Runs /> },
      { path: '/runs/:id', element: <RunDetail /> },
      { path: '/approvals', element: <Approvals /> },
      { path: '/approvals/:id', element: <Approval /> },
      { path: '/agents', element: <Agents /> },
      { path: '/agents/:role', element: <AgentRolePage /> },
      { path: '/agents/:role/compare', element: <AgentCompare /> },
      { path: '/agents/:role/new', element: <NewAgentVersion /> },
      { path: '/workflows', element: <Workflows /> },
      { path: '/workflows/:name/draft', element: <WorkflowDraftPage /> },
      { path: '/workflows/:name/:version', element: <WorkflowVersionPage /> },
      { path: '/projects', element: <Projects /> },
      { path: '/projects/:key', element: <ProjectPage /> },
      { path: '/projects/:key/change', element: <ProjectChange /> },
      { path: '/projects/:key/backlog', element: <Backlog /> },
      { path: '/projects/:key/iterations', element: <Iterations /> },
      { path: '/projects/:key/iterations/:number', element: <IterationPage /> },
      { path: '/projects/:key/requirements/new', element: <NewRequirement /> },
      { path: '/projects/:key/requirements/:number', element: <RequirementPage /> },
      { path: '/projects/:key/requirements/:number/change', element: <NewVersion /> },
      { path: '/projects/:key/requirements/:number/split', element: <SplitRequirement /> },
      { path: '/projects/:key/releases', element: <Releases /> },
      { path: '/projects/:key/releases/:number', element: <ReleasePage /> },
      { path: '/campaigns', element: <Campaigns /> },
      { path: '/campaigns/new', element: <NewCampaign /> },
      { path: '/campaigns/:id', element: <CampaignPage /> },
      { path: '/project-setup', element: <ProjectSetup /> },
      { path: '/new', element: <NewIntent /> },
      { path: '*', element: <NotFound /> },
    ],
  },
];

export function App({
  client,
  router,
}: {
  client: QueryClient;
  router: ReturnType<typeof createBrowserRouter>;
}) {
  return (
    <QueryClientProvider client={client}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  );
}
