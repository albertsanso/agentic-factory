import '@fontsource/inter/latin-400.css';
import '@fontsource/inter/latin-500.css';
import '@fontsource/inter/latin-600.css';
import '@fontsource/inter/latin-700.css';
import '@fontsource/jetbrains-mono/latin-400.css';
import '@fontsource/jetbrains-mono/latin-500.css';
import './theme.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { createBrowserRouter } from 'react-router';
import { App, routes } from './App';
import { createSessionClient } from './shell/session';

const root = document.getElementById('root');
if (root === null) {
  throw new Error('The page has no element "root"');
}
createRoot(root).render(
  <StrictMode>
    <App client={createSessionClient()} router={createBrowserRouter(routes, { basename: '/portal' })} />
  </StrictMode>,
);
