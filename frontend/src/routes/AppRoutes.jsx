import { Navigate, Route, Routes } from 'react-router-dom';

import { useAuth } from '../context/AuthContext';

import LoginPage from '../pages/LoginPage';
import DashboardLayout from '../components/layout/DashboardLayout';
import DashboardPage from '../pages/DashboardPage';
import RegistrationPage from '../pages/RegistrationPage';
import PerformancePage from '../pages/PerformancePage';
import EarlyWarningsPage from '../pages/EarlyWarningsPage';
import AIAdvisorPage from '../pages/AIAdvisorPage';
import FacultyToolPage from '../pages/FacultyToolPage';
import AutoUploadMarksPage from '../pages/AutoUploadMarksPage';

function Guard() {
    const { isAuthenticated } = useAuth();

    return isAuthenticated
        ? <DashboardLayout />
        : <Navigate to="/login" replace />;
}

function LoginGuard() {
    const { isAuthenticated } = useAuth();

    return isAuthenticated
        ? <Navigate to="/dashboard" />
        : <LoginPage />;
}

export default function AppRoutes() {
    return (
        <Routes>

            <Route
                path="/login"
                element={<LoginGuard />}
            />

            <Route element={<Guard />}>

                <Route
                    path="/dashboard"
                    element={<DashboardPage />}
                />

                <Route
                    path="/registration"
                    element={<RegistrationPage />}
                />

                <Route
                    path="/performance"
                    element={<PerformancePage />}
                />

                <Route
                    path="/early-warnings"
                    element={<EarlyWarningsPage />}
                />

                <Route
                    path="/early-warnings/assessment-template-generator"
                    element={<FacultyToolPage
                        title="Assessment Marking Template Generator"
                        description="Prepare a reusable marking rubric for your assessments."
                    />}
                />

                <Route
                    path="/early-warnings/makeup-request"
                    element={<FacultyToolPage
                        title="Makeup Request"
                        description="Review and manage requests for makeup assessments."
                    />}
                />

                <Route
                    path="/ai-advisor"
                    element={<AIAdvisorPage />}
                />

            </Route>

            <Route element={import.meta.env.DEV ? <DashboardLayout /> : <Guard />}>
                <Route
                    path="/early-warnings/auto-upload-marks"
                    element={<AutoUploadMarksPage />}
                />
            </Route>

            <Route
                path="/"
                element={<Navigate to="/dashboard" />}
            />

            <Route
                path="*"
                element={<Navigate to="/" />}
            />

        </Routes>
    );
}