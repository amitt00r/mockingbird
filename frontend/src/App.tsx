import { AppShell, Container, Group, Image, Text, Title } from '@mantine/core';
import { Link, Navigate, Route, Routes } from 'react-router-dom';
import { useHeaderHidden } from './chrome';
import { CandidateSwitcher } from './components/CandidateSwitcher';
import { NikolaiWidget } from './components/NikolaiWidget';
import { SettingsMenu } from './components/SettingsMenu';
import BillingPage from './pages/BillingPage';
import CandidatesPage from './pages/CandidatesPage';
import CompaniesPage from './pages/CompaniesPage';
import CompanyPage from './pages/CompanyPage';
import DashboardPage from './pages/DashboardPage';
import InterviewPage from './pages/InterviewPage';
import PastInterviewsPage from './pages/PastInterviewsPage';
import PreferencesPage from './pages/PreferencesPage';
import ProblemsPage from './pages/ProblemsPage';
import WhiteboardPage from './pages/WhiteboardPage';

export default function App() {
  return (
    <>
      <Routes>
        {/* Full page: the board takes the whole window, without the app header. */}
        <Route path="/whiteboard" element={<WhiteboardPage />} />
        <Route path="*" element={<Shell />} />
      </Routes>
      {/* Outside the routes, so his chat carries on when the whiteboard opens or closes. */}
      <NikolaiWidget />
    </>
  );
}

function Shell() {
  // Collapsed while the interview room's whiteboard is open (chrome.ts).
  const headerHidden = useHeaderHidden();
  return (
    <AppShell header={{ height: 60, collapsed: headerHidden }} padding="md">
      <AppShell.Header>
        <Container size="xl" h="100%">
          <Group h="100%" justify="space-between">
            <Link to="/" className="brand">
              <Group gap={8}>
                <Image src="/logo.png" alt="" w={36} h={36} />
                <Title order={4}>Mocking <Text span inherit fw={400}>Bird</Text></Title>
              </Group>
            </Link>
            <Group gap="xs">
              <CandidateSwitcher />
              <SettingsMenu />
            </Group>
          </Group>
        </Container>
      </AppShell.Header>
      <AppShell.Main className="app-main">
        <Container size="xl" py="md">
          <Routes>
            {/* Interviews is the landing page; it links to starting a new one. */}
            <Route path="/" element={<PastInterviewsPage />} />
            <Route path="/interviews/new" element={<PastInterviewsPage starting />} />
            <Route path="/interviews" element={<Navigate to="/" replace />} />
            <Route path="/interviews/:id" element={<InterviewPage />} />
            <Route path="/interviewers" element={<Navigate to="/companies" replace />} />
            <Route path="/candidates" element={<CandidatesPage />} />
            <Route path="/companies" element={<CompaniesPage />} />
            <Route path="/companies/:id" element={<CompanyPage />} />
            <Route path="/preferences" element={<PreferencesPage />} />
            <Route path="/dashboard" element={<DashboardPage />} />
            <Route path="/problems" element={<ProblemsPage />} />
            <Route path="/billing" element={<BillingPage />} />
            <Route path="*" element={<Text>Page not found.</Text>} />
          </Routes>
        </Container>
      </AppShell.Main>
    </AppShell>
  );
}
