import React, { useEffect, useState } from 'react';
import { Navigate, Route, Routes, useLocation, useNavigate } from 'react-router-dom';
import {
  Award,
  BarChart3,
  Bell,
  BookOpen,
  Bot,
  CalendarClock,
  ClipboardEdit,
  FileSpreadsheet,
  FileText,
  GraduationCap,
  Inbox,
  LogOut,
  ShieldCheck,
  Sliders,
  TrendingUp,
  UploadCloud,
  UserCheck,
  Users,
} from 'lucide-react';
import { api, getAuthToken, setAuthToken } from './api/client';
import LoginPage from './components/LoginPage';
import RegisterPage from './components/RegisterPage';
import PublicVerifyPage from './components/PublicVerifyPage';
import AdminDashboardView from './components/AdminDashboardView';
import StudentDashboardView from './components/StudentDashboardView';
import StudentProgressView from './components/StudentProgressView';
import StudentRequestsView from './components/StudentRequestsView';
import PerformanceAnalyticsView from './components/PerformanceAnalyticsView';
import MentorAdviseesView from './components/MentorAdviseesView';
import MarksEntryView from './components/MarksEntryView';
import MarksAssessmentsView from './components/MarksAssessmentsView';
import CourseSetupView from './components/CourseSetupView';
import StudentMarksheetsView from './components/StudentMarksheetsView';
import AutoUploadMarksView from './components/AutoUploadMarksView';
import RequestsCounsellingView from './components/RequestsCounsellingView';
import TasksScheduleView from './components/TasksScheduleView';
import AiTemplatesView from './components/AiTemplatesView';
import RecommendationsView from './components/RecommendationsView';
import AuditLogsView from './components/AuditLogsView';
import { LoadingState } from './components/ui/SharedUI';

const FACULTY_GROUPS = [
  {
    title: 'ACADEMICS',
    items: [
      { path: '/faculty/analytics', label: 'Overview & Analytics', icon: BarChart3 },
      { path: '/faculty/marks-entry', label: 'Marks Entry', icon: ClipboardEdit },
      { path: '/faculty/marks-assessments', label: 'Marks & Assessments', icon: BookOpen },
      { path: '/faculty/course-setup', label: 'Course Setup', icon: Sliders },
      { path: '/faculty/student-marksheets', label: 'Student Marksheets', icon: FileSpreadsheet },
      { path: '/faculty/auto-upload', label: 'Auto-Upload Marks', icon: UploadCloud },
    ],
  },
  {
    title: 'ADVISING & WORKFLOW',
    items: [
      { path: '/faculty/requests-counselling', label: 'Requests & Counselling', icon: Inbox },
      { path: '/faculty/tasks-schedule', label: 'Tasks & Schedule', icon: CalendarClock },
      { path: '/mentor', label: 'Advisee Tracker', icon: UserCheck, mentorOnly: true },
    ],
  },
  {
    title: 'INTELLIGENCE & RECORDS',
    items: [
      { path: '/faculty/ai-templates', label: 'AI Assistant & Templates', icon: Bot },
      { path: '/faculty/recommendations', label: 'Recommendation Letters', icon: Award },
      { path: '/faculty/audit-logs', label: 'Audit Logs', icon: ShieldCheck },
    ],
  },
];

function homeForRole(role) {
  if (role === 'STUDENT') return '/student';
  if (role === 'MENTOR') return '/mentor';
  if (role === 'DEPT_ADMIN' || role === 'SYS_ADMIN') return '/admin';
  return '/faculty/marks-entry';
}

export default function App() {
  const navigate = useNavigate();
  const location = useLocation();
  const [user, setUser] = useState(null);
  const [authReady, setAuthReady] = useState(false);
  const [courses, setCourses] = useState([]);
  const [selectedCourseCode, setSelectedCourseCode] = useState('SE 331');
  const [summary, setSummary] = useState(null);
  const [toast, setToast] = useState(null);

  const notify = (message, type = 'success') => {
    setToast({ message, type });
    setTimeout(() => setToast(null), 3500);
  };

  const loadWorkspaceMeta = async (activeRole) => {
    if (activeRole === 'STUDENT') return;
    try {
      const [cList, sum] = await Promise.all([api.getCourses(), api.getSummary()]);
      setCourses(cList);
      setSummary(sum);
      if (cList.length > 0 && !cList.some((c) => c.code === selectedCourseCode)) {
        setSelectedCourseCode(cList[0].code);
      }
    } catch {
      // ignore if role doesn't load faculty summary
    }
  };

  useEffect(() => {
    const token = getAuthToken();
    if (!token) {
      setAuthReady(true);
      return;
    }
    api
      .me()
      .then((res) => {
        setUser(res.user);
        loadWorkspaceMeta(res.user.activeRole);
      })
      .catch(() => {
        setAuthToken(null);
        setUser(null);
      })
      .finally(() => setAuthReady(true));
  }, []);

  const handleAuthenticated = (res) => {
    if (res.token) setAuthToken(res.token);
    setUser(res.user);
    loadWorkspaceMeta(res.user.activeRole);
    navigate(homeForRole(res.user.activeRole), { replace: true });
    notify(`Signed in as ${res.user.fullName} (${res.user.activeRole})`);
  };

  const handleSwitchRole = async (newRole) => {
    try {
      const res = await api.switchRole(newRole);
      if (res.token) setAuthToken(res.token);
      setUser(res.user);
      await loadWorkspaceMeta(res.user.activeRole);
      navigate(homeForRole(res.user.activeRole), { replace: true });
      notify(`Switched active role to ${res.user.activeRole}`);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleLogout = async () => {
    try {
      await api.logout();
    } catch {
      // ignore
    }
    setAuthToken(null);
    setUser(null);
    setCourses([]);
    setSummary(null);
    navigate('/login', { replace: true });
  };

  if (!authReady) {
    return (
      <div className="min-h-screen bg-slate-50 flex items-center justify-center p-6">
        <LoadingState message="Restoring Acadex session..." />
      </div>
    );
  }

  // Public routes
  if (!user) {
    return (
      <Routes>
        <Route path="/login" element={<LoginPage onAuthenticated={handleAuthenticated} />} />
        <Route path="/register" element={<RegisterPage onAuthenticated={handleAuthenticated} />} />
        <Route path="/verify" element={<PublicVerifyPage />} />
        <Route path="/verify/:code" element={<PublicVerifyPage />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }

  const activeRole = user.activeRole;
  const isStudent = activeRole === 'STUDENT';
  const isAdmin = activeRole === 'DEPT_ADMIN' || activeRole === 'SYS_ADMIN';
  const selectedCourse = courses.find((c) => c.code === selectedCourseCode) || courses[0];
  const notificationCount = (summary?.openTicketsCount || 0) + (summary?.pendingTasksCount || 0);

  return (
    <div className="min-h-screen flex bg-slate-50 text-slate-900">
      {/* Dark Forest-Teal Sidebar (#0b2926) */}
      <aside className="w-72 bg-[#0b2926] text-slate-100 flex flex-col shrink-0 border-r border-[#134e4a]/60">
        <div className="px-5 py-5 border-b border-white/10">
          <div className="flex items-center gap-3">
            <div className="w-10 h-10 rounded-xl bg-emerald-500/20 border border-emerald-400/40 flex items-center justify-center">
              <GraduationCap className="w-5 h-5 text-emerald-300" />
            </div>
            <div>
              <h1 className="text-lg font-bold tracking-tight text-white leading-tight">Acadex</h1>
              <p className="text-[11px] font-medium text-emerald-300/90 uppercase tracking-wider">
                Academic Hub
              </p>
            </div>
          </div>
        </div>

        <nav className="flex-1 px-3 py-4 space-y-6 overflow-y-auto">
          {isStudent && (
            <div>
              <div className="px-3 mb-2 text-[10px] font-bold tracking-widest text-teal-300/60 uppercase">
                STUDENT PORTAL
              </div>
              <div className="space-y-1">
                <button
                  onClick={() => navigate('/student')}
                  className={`w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-[13px] font-medium transition ${
                    location.pathname === '/student'
                      ? 'bg-[#134e4a] text-white border-l-4 border-emerald-400'
                      : 'text-teal-100/80 hover:bg-white/5 hover:text-white'
                  }`}
                >
                  <GraduationCap className="w-4 h-4 text-emerald-300" />
                  My Student Dashboard
                </button>
                <button
                  onClick={() => navigate('/student/progress')}
                  className={`w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-[13px] font-medium transition ${
                    location.pathname === '/student/progress'
                      ? 'bg-[#134e4a] text-white border-l-4 border-emerald-400'
                      : 'text-teal-100/80 hover:bg-white/5 hover:text-white'
                  }`}
                >
                  <TrendingUp className="w-4 h-4 text-emerald-300" />
                  My Progress
                </button>
                <button
                  onClick={() => navigate('/student/requests')}
                  className={`w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-[13px] font-medium transition ${
                    location.pathname === '/student/requests' ? 'bg-[#134e4a] text-white border-l-4 border-emerald-400' : 'text-teal-100/80 hover:bg-white/5 hover:text-white'
                  }`}
                >
                  <Inbox className="w-4 h-4 text-emerald-300" />
                  Academic Requests
                </button>
              </div>
            </div>
          )}

          {isAdmin && (
            <div>
              <div className="px-3 mb-2 text-[10px] font-bold tracking-widest text-teal-300/60 uppercase">
                ADMINISTRATION
              </div>
              <button
                onClick={() => navigate('/admin')}
                className={`w-full flex items-center gap-2.5 px-3 py-2.5 rounded-xl text-[13px] font-medium transition ${
                  location.pathname.startsWith('/admin')
                    ? 'bg-[#134e4a] text-white border-l-4 border-emerald-400'
                    : 'text-teal-100/80 hover:bg-white/5 hover:text-white'
                }`}
              >
                <Users className="w-4 h-4 text-emerald-300" />
                Admin Panel Dashboard
              </button>
            </div>
          )}

          {!isStudent &&
            FACULTY_GROUPS.map((group) => (
              <div key={group.title}>
                <div className="px-3 mb-2 text-[10px] font-bold tracking-widest text-teal-300/60 uppercase">
                  {group.title}
                </div>
                <div className="space-y-1">
                  {group.items
                    .filter((item) => !item.mentorOnly || activeRole === 'MENTOR' || user.roles?.includes('MENTOR'))
                    .map((item) => {
                    const Icon = item.icon;
                    const active = location.pathname === item.path;
                    return (
                      <button
                        key={item.path}
                        onClick={() => navigate(item.path)}
                        className={`w-full flex items-center justify-between px-3 py-2.5 rounded-xl text-[13px] font-medium transition ${
                          active
                            ? 'bg-[#134e4a] text-white border-l-4 border-emerald-400 shadow-sm'
                            : 'text-teal-100/80 hover:bg-white/5 hover:text-white'
                        }`}
                      >
                        <span className="flex items-center gap-2.5 truncate">
                          <Icon className={`w-4 h-4 shrink-0 ${active ? 'text-emerald-300' : 'text-teal-300/70'}`} />
                          <span className="truncate">{item.label}</span>
                        </span>
                      </button>
                    );
                  })}
                </div>
              </div>
            ))}
        </nav>

        <div className="px-4 py-3.5 border-t border-white/10 text-[11px] text-teal-200/70">
          DIU • Dept. of Software Engineering
          <div className="text-[10px] text-teal-300/50 mt-0.5">Signed in: {user.username}</div>
        </div>
      </aside>

      {/* Main Content Shell */}
      <div className="flex-1 flex flex-col min-w-0">
        <header className="bg-white border-b border-slate-200 px-6 py-3.5 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            {!isStudent ? (
              <>
                <span className="text-[11px] font-bold tracking-wider text-slate-400 uppercase">
                  SELECTED COURSE
                </span>
                <select
                  value={selectedCourseCode}
                  onChange={(e) => setSelectedCourseCode(e.target.value)}
                  className="px-3.5 py-2 text-sm font-semibold text-slate-800 bg-slate-50 border border-slate-200 rounded-xl"
                >
                  {courses.map((c) => (
                    <option key={c.code} value={c.code}>
                      {c.code} - {c.title}
                    </option>
                  ))}
                </select>
              </>
            ) : (
              <span className="text-sm font-bold text-slate-800">Student Academic Portal</span>
            )}
          </div>

          <div className="flex flex-wrap items-center gap-2.5">
            {user.roles?.length > 1 && (
              <select
                aria-label="Switch Role"
                value={activeRole}
                onChange={(e) => handleSwitchRole(e.target.value)}
                className="px-2.5 py-1.5 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50 text-slate-700"
              >
                {user.roles.map((r) => (
                  <option key={r} value={r}>
                    Role: {r}
                  </option>
                ))}
              </select>
            )}

            {!isStudent && (
              <button
                onClick={() => navigate('/faculty/requests-counselling')}
                className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-slate-100 hover:bg-slate-200 text-slate-700 text-xs font-semibold"
              >
                <Bell className="w-4 h-4 text-slate-600" />
                <span className="inline-flex items-center justify-center min-w-[20px] h-5 px-1.5 rounded-full bg-emerald-600 text-white text-[11px] font-bold">
                  {notificationCount}
                </span>
              </button>
            )}

            <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-800 text-xs font-semibold">
              <span className="w-2 h-2 rounded-full bg-emerald-500" />
              {user.fullName} · {activeRole}
            </div>

            <button
              onClick={handleLogout}
              className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
            >
              <LogOut className="w-3.5 h-3.5" />
              Logout
            </button>
          </div>
        </header>

        <main className="flex-1 p-6 overflow-y-auto">
          <Routes>
            <Route path="/login" element={<Navigate to={homeForRole(activeRole)} replace />} />
            <Route path="/register" element={<Navigate to={homeForRole(activeRole)} replace />} />
            <Route path="/verify" element={<PublicVerifyPage />} />
            <Route path="/verify/:code" element={<PublicVerifyPage />} />

            <Route
              path="/student"
              element={isStudent ? <StudentDashboardView notify={notify} /> : <Navigate to={homeForRole(activeRole)} replace />}
            />
            <Route
              path="/student/progress"
              element={isStudent ? <StudentProgressView /> : <Navigate to={homeForRole(activeRole)} replace />}
            />
            <Route
              path="/student/requests"
              element={isStudent ? <StudentRequestsView notify={notify} /> : <Navigate to={homeForRole(activeRole)} replace />}
            />
            <Route
              path="/admin"
              element={isAdmin ? <AdminDashboardView notify={notify} /> : <Navigate to={homeForRole(activeRole)} replace />}
            />

            {!isStudent && (
              <>
                <Route
                  path="/faculty/analytics"
                  element={<PerformanceAnalyticsView selectedCourseCode={selectedCourseCode} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route path="/mentor" element={<MentorAdviseesView />} />
                <Route
                  path="/faculty/marks-entry"
                  element={<MarksEntryView courseCode={selectedCourseCode} course={selectedCourse} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/marks-assessments"
                  element={<MarksAssessmentsView courseCode={selectedCourseCode} course={selectedCourse} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/course-setup"
                  element={<CourseSetupView courseCode={selectedCourseCode} course={selectedCourse} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/student-marksheets"
                  element={<StudentMarksheetsView courseCode={selectedCourseCode} course={selectedCourse} notify={notify} />}
                />
                <Route
                  path="/faculty/auto-upload"
                  element={<AutoUploadMarksView courses={courses} selectedCourseCode={selectedCourseCode} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/requests-counselling"
                  element={<RequestsCounsellingView notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/tasks-schedule"
                  element={<TasksScheduleView notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/ai-templates"
                  element={<AiTemplatesView selectedCourseCode={selectedCourseCode} notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route
                  path="/faculty/recommendations"
                  element={<RecommendationsView notify={notify} onMutated={() => loadWorkspaceMeta(activeRole)} />}
                />
                <Route path="/faculty/audit-logs" element={<AuditLogsView notify={notify} />} />
              </>
            )}

            <Route path="*" element={<Navigate to={homeForRole(activeRole)} replace />} />
          </Routes>
        </main>
      </div>

      {toast && (
        <div
          className={`fixed bottom-5 right-5 z-50 px-4 py-2.5 rounded-xl shadow-lg text-xs font-semibold text-white flex items-center gap-2 ${
            toast.type === 'error' ? 'bg-rose-600' : 'bg-[#0b2926]'
          }`}
        >
          <FileText className="w-3.5 h-3.5 text-emerald-300" />
          {toast.message}
        </div>
      )}
    </div>
  );
}
