import { useSyncExternalStore } from 'react';
import { ProblemPage } from './pages/ProblemPage';
import { ProblemsPage } from './pages/ProblemsPage';
import { TimetablePage } from './pages/TimetablePage';

function subscribe(onChange: () => void) {
  window.addEventListener('hashchange', onChange);
  return () => {
    window.removeEventListener('hashchange', onChange);
  };
}

function Route() {
  const hash = useSyncExternalStore(subscribe, () => window.location.hash);
  const [, section, id] = hash.split('/');
  if (section === 'problems' && id) return <ProblemPage key={id} problemId={id} />;
  if (section === 'timetables' && id) return <TimetablePage key={id} timetableId={id} />;
  return <ProblemsPage />;
}

export function App() {
  return (
    <>
      <header>
        <a href="#/">Generador de horarios</a>
      </header>
      <main>
        <Route />
      </main>
    </>
  );
}
