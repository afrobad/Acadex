import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  BarChart3,
  CheckCircle2,
  Download,
  Eye,
  FileSpreadsheet,
  Mail,
  RefreshCw,
  Search,
  Send,
  Ticket,
  TrendingDown,
  Users,
  X,
} from 'lucide-react';
import {
  ArcElement,
  BarElement,
  CategoryScale,
  Chart as ChartJS,
  Legend,
  LinearScale,
  LineElement,
  PointElement,
  Tooltip,
} from 'chart.js';
import { Bar, Doughnut, Line } from 'react-chartjs-2';
import { api } from '../api/client';
import { EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

ChartJS.register(
  CategoryScale,
  LinearScale,
  BarElement,
  ArcElement,
  PointElement,
  LineElement,
  Tooltip,
  Legend
);

const STATUS_BADGE = {
  AT_RISK: 'bg-rose-50 text-rose-700 border border-rose-200',
  ON_TRACK: 'bg-emerald-50 text-emerald-700 border border-emerald-200',
  'Insufficient Data': 'bg-slate-100 text-slate-600 border border-slate-200',
};

const ALERT_STATUS_BADGE = {
  NEW: 'bg-rose-50 text-rose-700 border border-rose-200',
  REVIEWED: 'bg-amber-50 text-amber-700 border border-amber-200',
  FOLLOWED_UP: 'bg-emerald-50 text-emerald-700 border border-emerald-200',
};

export default function PerformanceAnalyticsView({ selectedCourseCode, notify, onMutated }) {
  const [sections, setSections] = useState([]);
  const [semesterFilter, setSemesterFilter] = useState('');
  const [selectedSectionId, setSelectedSectionId] = useState('');
  const [studentQuery, setStudentQuery] = useState('');
  const [analytics, setAnalytics] = useState(null);
  const [outbox, setOutbox] = useState([]);
  const [alertFilter, setAlertFilter] = useState('ALL');
  const [noteEdits, setNoteEdits] = useState({});
  const [loading, setLoading] = useState(true);
  const [busyAction, setBusyAction] = useState('');
  const [error, setError] = useState('');
  const [detailStudent, setDetailStudent] = useState(null);
  const [customWarningMsg, setCustomWarningMsg] = useState('');

  const loadSections = async (sem = semesterFilter) => {
    const list = await api.getAnalyticsSections(sem);
    setSections(list);
    if (list.length > 0) {
      const matched = list.find((s) => s.courseCode === selectedCourseCode);
      const nextId = selectedSectionId && list.some((s) => String(s.sectionId) === String(selectedSectionId))
        ? selectedSectionId
        : String((matched || list[0]).sectionId);
      setSelectedSectionId(nextId);
      return nextId;
    }
    setSelectedSectionId('');
    setAnalytics(null);
    return null;
  };

  const loadSectionData = async (secId, query = studentQuery) => {
    if (!secId) return;
    setLoading(true);
    setError('');
    try {
      const [data, logs] = await Promise.all([
        api.getSectionAnalytics(secId, query),
        api.getSectionOutbox(secId),
      ]);
      setAnalytics(data);
      setOutbox(logs);
      const notes = {};
      (data.alerts || []).forEach((a) => {
        notes[a.id] = a.followUpNote || '';
      });
      setNoteEdits(notes);
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    let active = true;
    (async () => {
      setLoading(true);
      try {
        const list = await api.getAnalyticsSections(semesterFilter);
        if (!active) return;
        setSections(list);
        if (list.length > 0) {
          const matched = list.find((s) => s.courseCode === selectedCourseCode) || list[0];
          const secId = String(matched.sectionId);
          setSelectedSectionId(secId);
          await loadSectionData(secId, studentQuery);
        } else {
          setLoading(false);
        }
      } catch (e) {
        if (active) {
          setError(e.message);
          setLoading(false);
        }
      }
    })();
    return () => {
      active = false;
    };
  }, [selectedCourseCode, semesterFilter]);

  const handleSelectSection = (newId) => {
    setSelectedSectionId(newId);
    loadSectionData(newId, studentQuery);
  };

  const handleEvaluate = async () => {
    if (!selectedSectionId) return;
    setBusyAction('evaluate');
    try {
      const data = await api.evaluateSectionAnalytics(selectedSectionId);
      setAnalytics(data);
      notify?.('Deterministic FR-03 rules re-evaluated and alerts synced.');
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const handleSendAlertEmail = async (alertId, msg = '') => {
    setBusyAction(`email-${alertId}`);
    try {
      const res = await api.sendAlertEmail(alertId, msg);
      await loadSectionData(selectedSectionId, studentQuery);
      onMutated?.();
      notify?.(`Warning email queued (${res.emailOutbox?.status || 'SENT'}) to ${res.alert?.studentName}.`);
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const handleSendStudentWarning = async (studentRegId, msg = '') => {
    if (!selectedSectionId) return;
    setBusyAction(`student-warn-${studentRegId}`);
    try {
      const res = await api.sendStudentWarning(selectedSectionId, studentRegId, msg);
      await loadSectionData(selectedSectionId, studentQuery);
      setCustomWarningMsg('');
      onMutated?.();
      notify?.(`Warning email sent (${res.emailOutbox?.status}) to ${res.alert?.studentEmail}.`);
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const handleSendAllWarnings = async () => {
    if (!selectedSectionId) return;
    setBusyAction('bulk-warn');
    try {
      const res = await api.sendSectionWarnings(selectedSectionId);
      await loadSectionData(selectedSectionId, studentQuery);
      onMutated?.();
      notify?.(`Dispatched ${res.emailsSentCount || 0} warning email(s) to at-risk students.`);
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const handleUpdateAlert = async (alertId, status) => {
    setBusyAction(`update-${alertId}`);
    try {
      await api.updateAlert(alertId, {
        status,
        followUpNote: noteEdits[alertId] ?? '',
      });
      await loadSectionData(selectedSectionId, studentQuery);
      notify?.(`Alert #${alertId} saved (${status}).`);
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const handleCreateTicket = async (alertId) => {
    setBusyAction(`ticket-${alertId}`);
    try {
      const res = await api.createTicketFromAlert(alertId);
      await loadSectionData(selectedSectionId, studentQuery);
      onMutated?.();
      notify?.(`Created Counselling Ticket ${res.ticket?.ticketCode}.`);
    } catch (e) {
      notify?.(e.message, 'error');
    } finally {
      setBusyAction('');
    }
  };

  const filteredAlerts = useMemo(() => {
    const list = analytics?.alerts || [];
    if (alertFilter === 'ALL') return list;
    return list.filter((a) => a.status === alertFilter);
  }, [analytics, alertFilter]);

  const barData = useMemo(() => {
    const evaluated = (analytics?.students || []).filter((s) => s.preFinalPercentage != null);
    return {
      labels: evaluated.map((s) => s.studentRegId),
      datasets: [
        {
          label: 'Pre-Final %',
          data: evaluated.map((s) => s.preFinalPercentage),
          backgroundColor: evaluated.map((s) =>
            s.riskStatus === 'AT_RISK' ? 'rgba(225, 29, 72, 0.78)' : 'rgba(13, 148, 136, 0.85)'
          ),
          borderRadius: 6,
        },
        {
          label: 'Attendance %',
          data: evaluated.map((s) => s.attendancePercentage ?? 0),
          backgroundColor: 'rgba(15, 23, 42, 0.25)',
          borderRadius: 6,
        },
      ],
    };
  }, [analytics]);

  const doughnutData = useMemo(() => {
    const dist = analytics?.distribution || { onTrack: 0, atRisk: 0, insufficientData: 0 };
    return {
      labels: ['On Track', 'At Risk', 'Insufficient Data'],
      datasets: [
        {
          data: [dist.onTrack || 0, dist.atRisk || 0, dist.insufficientData || 0],
          backgroundColor: ['#10b981', '#e11d48', '#94a3b8'],
          borderWidth: 0,
        },
      ],
    };
  }, [analytics]);

  const detailLineData = useMemo(() => {
    const pts = detailStudent?.assessmentTimeline || [];
    return {
      labels: pts.map((p) => p.title.replace(/^SE \d+\s*/, '')),
      datasets: [
        {
          label: 'Assessment Score (%)',
          data: pts.map((p) => p.percentage),
          borderColor: '#0d9488',
          backgroundColor: 'rgba(13, 148, 136, 0.15)',
          tension: 0.3,
          pointRadius: 5,
        },
      ],
    };
  }, [detailStudent]);

  return (
    <div className="space-y-6">
      {/* Header & Section Filters */}
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-col lg:flex-row lg:items-center lg:justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-xs font-bold text-emerald-700 uppercase tracking-wider">
            <BarChart3 className="w-4 h-4" />
            FR-03 Deterministic Performance Tracker
          </div>
          <h2 className="text-xl font-bold text-slate-900 mt-1">
            Overview, Pre-Final Standings & Early Warning System
          </h2>
          <p className="text-xs text-slate-500 mt-0.5">
            Ranks students strictly from completed pre-final components and flags attendance (&lt;
            {analytics?.thresholds?.attendanceThreshold ?? 60}%) or performance declines (&ge;
            {analytics?.thresholds?.declineThreshold ?? 15}% / {analytics?.thresholds?.gpaDropThreshold ?? 0.5} GPA).
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <button
            onClick={handleEvaluate}
            disabled={busyAction === 'evaluate' || !selectedSectionId}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${busyAction === 'evaluate' ? 'animate-spin' : ''}`} />
            Re-Evaluate Rules
          </button>
          <button
            onClick={handleSendAllWarnings}
            disabled={busyAction === 'bulk-warn' || !selectedSectionId}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold"
          >
            <Mail className="w-3.5 h-3.5" />
            Send Pending Warnings
          </button>
          <button
            onClick={() => selectedSectionId && api.exportAnalyticsXlsx(selectedSectionId)}
            disabled={!selectedSectionId}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold"
          >
            <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-300" />
            Export Excel
          </button>
          <button
            onClick={() => selectedSectionId && api.exportAnalyticsPdf(selectedSectionId)}
            disabled={!selectedSectionId}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
          >
            <Download className="w-3.5 h-3.5" />
            Export PDF
          </button>
        </div>
      </div>

      {/* Filters */}
      <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm grid grid-cols-1 md:grid-cols-3 gap-3">
        <div>
          <label className="block text-[11px] font-bold text-slate-500 uppercase mb-1">
            Section
          </label>
          <select
            aria-label="Analytics Section Select"
            value={selectedSectionId}
            onChange={(e) => handleSelectSection(e.target.value)}
            className="w-full px-3 py-2 text-sm border border-slate-200 rounded-xl bg-slate-50 font-medium"
          >
            {sections.map((s) => (
              <option key={s.sectionId} value={s.sectionId}>
                {s.courseCode} — Sec {s.sectionName} ({s.semester}) [{s.courseType}]
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="block text-[11px] font-bold text-slate-500 uppercase mb-1">
            Semester Filter
          </label>
          <select
            aria-label="Semester Filter"
            value={semesterFilter}
            onChange={(e) => setSemesterFilter(e.target.value)}
            className="w-full px-3 py-2 text-sm border border-slate-200 rounded-xl bg-slate-50 font-medium"
          >
            <option value="">All Semesters</option>
            <option value="Fall 2026">Fall 2026</option>
            <option value="Spring 2026">Spring 2026</option>
          </select>
        </div>

        <div>
          <label className="block text-[11px] font-bold text-slate-500 uppercase mb-1">
            Search Student
          </label>
          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              type="text"
              value={studentQuery}
              onChange={(e) => {
                const q = e.target.value;
                setStudentQuery(q);
                if (selectedSectionId) loadSectionData(selectedSectionId, q);
              }}
              placeholder="Filter by ID (e.g. 241-35-103) or name..."
              className="w-full pl-9 pr-3 py-2 text-sm border border-slate-200 rounded-xl bg-slate-50"
            />
          </div>
        </div>
      </div>

      {error && <ErrorBanner message={error} />}

      {loading ? (
        <LoadingState message="Computing deterministic FR-03 pre-final analytics..." />
      ) : !analytics ? (
        <EmptyState title="No sections found" message="No teaching sections match the current filter." />
      ) : (
        <>
          {/* KPI Strip */}
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
            <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-500">Pre-Final Class Avg</span>
                <span className="px-2 py-0.5 rounded-full text-[10px] font-bold bg-teal-50 text-teal-800 border border-teal-200">
                  {analytics.finalPending ? 'Final Pending' : 'Complete'}
                </span>
              </div>
              <div className="text-2xl font-bold text-slate-900 mt-2">
                {analytics.classAveragePreFinalPct}%
              </div>
              <div className="text-xs text-slate-500 mt-1">
                {analytics.courseCode} · Sec {analytics.sectionName}
              </div>
            </div>

            <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-500">Average Attendance</span>
                <Users className="w-4 h-4 text-teal-600" />
              </div>
              <div className="text-2xl font-bold text-slate-900 mt-2">
                {analytics.classAverageAttendancePct}%
              </div>
              <div className="text-xs text-slate-500 mt-1">
                Minimum policy rule: {analytics.thresholds?.attendanceThreshold}%
              </div>
            </div>

            <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-500">At-Risk Students</span>
                <AlertTriangle className="w-4 h-4 text-rose-600" />
              </div>
              <div className="text-2xl font-bold text-rose-700 mt-2">
                {analytics.atRiskCount}
              </div>
              <div className="text-xs text-slate-500 mt-1">
                {analytics.activeAlertsCount} active warning alert(s)
              </div>
            </div>

            <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold text-slate-500">Evaluated Cohort</span>
                <CheckCircle2 className="w-4 h-4 text-emerald-600" />
              </div>
              <div className="text-2xl font-bold text-slate-900 mt-2">
                {analytics.evaluatedCount} / {analytics.enrolledCount}
              </div>
              <div className="text-xs text-slate-500 mt-1">
                {analytics.insufficientDataCount} marked Insufficient Data
              </div>
            </div>
          </div>

          {/* Charts */}
          <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
            <div className="lg:col-span-2 bg-white border border-slate-200 rounded-2xl p-5 shadow-sm">
              <h3 className="text-sm font-bold text-slate-800 mb-3">
                Pre-Final Standing (%) vs Attendance (%) by Student
              </h3>
              <div className="h-64">
                <Bar
                  data={barData}
                  options={{
                    responsive: true,
                    maintainAspectRatio: false,
                    scales: { y: { beginAtZero: true, max: 100 } },
                  }}
                />
              </div>
            </div>

            <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-col justify-between">
              <div>
                <h3 className="text-sm font-bold text-slate-800 mb-3">Risk Cohort Breakdown</h3>
                <div className="h-48 flex items-center justify-center">
                  <Doughnut
                    data={doughnutData}
                    options={{ responsive: true, maintainAspectRatio: false }}
                  />
                </div>
              </div>
              <div className="mt-3 p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs text-slate-600">
                <span className="font-semibold text-slate-800">Deterministic Audit Guard:</span>{' '}
                Students with zero attendance &amp; assessment records show{' '}
                <span className="font-semibold">Insufficient Data</span> and trigger zero false alerts.
              </div>
            </div>
          </div>

          {/* Ranked Student Table */}
          <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
            <div className="px-5 py-4 border-b border-slate-200 flex items-center justify-between">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Pre-Final Class Standing &amp; Position Table
                </h3>
                <p className="text-xs text-slate-500">
                  Positions computed strictly from completed components ({analytics.finalPending ? 'excluding pending Final-Term' : 'all components'}).
                </p>
              </div>
            </div>
            <div className="overflow-x-auto">
              <table className="w-full text-left border-collapse text-sm">
                <thead className="bg-slate-50 text-[11px] uppercase tracking-wider text-slate-500 border-b border-slate-200">
                  <tr>
                    <th className="px-4 py-3 font-bold">Position</th>
                    <th className="px-4 py-3 font-bold">Student</th>
                    <th className="px-4 py-3 font-bold">Pre-Final Score</th>
                    <th className="px-4 py-3 font-bold">Pre-Final % / Est.</th>
                    <th className="px-4 py-3 font-bold">Attendance</th>
                    <th className="px-4 py-3 font-bold">Risk Status</th>
                    <th className="px-4 py-3 font-bold">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {analytics.students.map((s) => (
                    <tr key={s.studentId} className="hover:bg-slate-50/70">
                      <td className="px-4 py-3 font-bold text-slate-800 whitespace-nowrap">
                        {s.rank ? (
                          <span className="inline-flex items-center px-2.5 py-1 rounded-lg bg-[#0b2926] text-emerald-300 text-xs">
                            {s.rankDisplay}
                          </span>
                        ) : (
                          <span className="text-xs text-slate-400">N/A</span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <div className="font-semibold text-slate-900">{s.fullName}</div>
                        <div className="text-xs text-slate-500 font-mono">{s.studentRegId}</div>
                      </td>
                      <td className="px-4 py-3 text-slate-700 font-medium">
                        {s.preFinalScore != null ? (
                          <>
                            {s.preFinalScore} / {s.preFinalMax}
                            {analytics.finalPending && (
                              <span className="ml-1.5 text-[10px] text-amber-700 bg-amber-50 px-1.5 py-0.5 rounded border border-amber-200">
                                Final Pending
                              </span>
                            )}
                          </>
                        ) : (
                          <span className="text-xs text-slate-400">—</span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        {s.preFinalPercentage != null ? (
                          <span className="font-bold text-slate-900">
                            {s.preFinalPercentage}% ({s.estimatedLetterGrade})
                          </span>
                        ) : (
                          <span className="text-xs text-slate-400">Insufficient Data</span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        {s.attendancePercentage != null ? (
                          <span
                            className={`font-semibold ${
                              s.attendancePercentage < (analytics.thresholds?.attendanceThreshold ?? 60)
                                ? 'text-rose-700'
                                : 'text-slate-700'
                            }`}
                          >
                            {s.attendancePercentage}% ({s.presentCount}/{s.totalClasses})
                          </span>
                        ) : (
                          <span className="text-xs text-slate-400">No records</span>
                        )}
                      </td>
                      <td className="px-4 py-3">
                        <span
                          className={`inline-flex items-center px-2.5 py-1 rounded-full text-xs font-semibold ${
                            STATUS_BADGE[s.riskStatus] || STATUS_BADGE['Insufficient Data']
                          }`}
                        >
                          {s.riskStatus === 'AT_RISK' && <TrendingDown className="w-3 h-3 mr-1" />}
                          {s.riskStatus}
                        </span>
                        {s.riskFlags?.length > 0 && (
                          <div className="text-[11px] text-rose-600 mt-1">
                            {s.riskFlags.join(', ')}
                          </div>
                        )}
                      </td>
                      <td className="px-4 py-3 whitespace-nowrap">
                        <div className="flex items-center gap-2">
                          <button
                            onClick={() => {
                              setDetailStudent(s);
                              setCustomWarningMsg('');
                            }}
                            className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg border border-slate-200 hover:bg-slate-100 text-xs font-semibold text-slate-700"
                          >
                            <Eye className="w-3.5 h-3.5" />
                            Inspect
                          </button>
                          {s.riskStatus === 'AT_RISK' && (
                            <button
                              onClick={() => handleSendStudentWarning(s.studentRegId)}
                              disabled={busyAction === `student-warn-${s.studentRegId}`}
                              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-lg bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold"
                            >
                              <Mail className="w-3.5 h-3.5" />
                              Send Warning
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

          {/* Early Warning Alerts Queue */}
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Early Warning Alerts &amp; Follow-Up Tracker
                </h3>
                <p className="text-xs text-slate-500">
                  Review triggered rules, dispatch warning emails, record advising notes, or convert to counselling tickets.
                </p>
              </div>
              <div className="flex items-center gap-1.5">
                {['ALL', 'NEW', 'REVIEWED', 'FOLLOWED_UP'].map((st) => (
                  <button
                    key={st}
                    onClick={() => setAlertFilter(st)}
                    className={`px-3 py-1.5 rounded-xl text-xs font-semibold border ${
                      alertFilter === st
                        ? 'bg-[#0b2926] text-white border-[#0b2926]'
                        : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
                    }`}
                  >
                    {st}
                  </button>
                ))}
              </div>
            </div>

            {filteredAlerts.length === 0 ? (
              <EmptyState
                title="No alerts match this filter"
                message="Zero early-warning alerts for the selected status."
              />
            ) : (
              <div className="space-y-3">
                {filteredAlerts.map((alert) => (
                  <div
                    key={alert.id}
                    className="border border-slate-200 rounded-xl p-4 bg-slate-50/50 space-y-3"
                  >
                    <div className="flex flex-wrap items-start justify-between gap-3">
                      <div>
                        <div className="flex flex-wrap items-center gap-2">
                          <span className="font-bold text-slate-900 text-sm">
                            {alert.studentName} ({alert.studentRegId})
                          </span>
                          <span className="px-2 py-0.5 rounded-full text-[11px] font-bold bg-rose-100 text-rose-800">
                            {alert.alertType}
                          </span>
                          <span
                            className={`px-2 py-0.5 rounded-full text-[11px] font-bold ${
                              ALERT_STATUS_BADGE[alert.status] || 'bg-slate-100 text-slate-700'
                            }`}
                          >
                            {alert.status}
                          </span>
                          {alert.emailSent && (
                            <span className="px-2 py-0.5 rounded-full text-[11px] font-semibold bg-emerald-50 text-emerald-700 border border-emerald-200">
                              Email Sent
                            </span>
                          )}
                        </div>
                        <p className="text-xs text-slate-700 mt-1">{alert.message}</p>
                        {alert.recommendedAction && (
                          <p className="text-xs text-teal-800 mt-1 font-medium">
                            Recommended: {alert.recommendedAction}
                          </p>
                        )}
                      </div>

                      <div className="flex flex-wrap items-center gap-2">
                        <button
                          onClick={() => handleSendAlertEmail(alert.id)}
                          disabled={busyAction === `email-${alert.id}`}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold"
                        >
                          <Send className="w-3.5 h-3.5" />
                          {alert.emailSent ? 'Resend Warning Email' : 'Send Warning Email'}
                        </button>
                        <button
                          onClick={() => handleCreateTicket(alert.id)}
                          disabled={busyAction === `ticket-${alert.id}`}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 bg-white hover:bg-slate-50 text-xs font-semibold text-slate-700"
                        >
                          <Ticket className="w-3.5 h-3.5" />
                          Create Counselling Ticket
                        </button>
                      </div>
                    </div>

                    <div className="flex flex-col sm:flex-row items-stretch sm:items-center gap-2 pt-2 border-t border-slate-200/80">
                      <input
                        type="text"
                        value={noteEdits[alert.id] ?? ''}
                        onChange={(e) =>
                          setNoteEdits((prev) => ({ ...prev, [alert.id]: e.target.value }))
                        }
                        placeholder="Add advising follow-up note..."
                        className="flex-1 px-3 py-1.5 text-xs bg-white border border-slate-200 rounded-xl"
                      />
                      <select
                        aria-label={`Status for alert ${alert.id}`}
                        defaultValue={alert.status}
                        onChange={(e) => handleUpdateAlert(alert.id, e.target.value)}
                        className="px-2.5 py-1.5 text-xs border border-slate-200 rounded-xl bg-white font-semibold"
                      >
                        <option value="NEW">NEW</option>
                        <option value="REVIEWED">REVIEWED</option>
                        <option value="FOLLOWED_UP">FOLLOWED_UP</option>
                      </select>
                      <button
                        onClick={() => handleUpdateAlert(alert.id, alert.status)}
                        disabled={busyAction === `update-${alert.id}`}
                        className="px-3 py-1.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold"
                      >
                        Save Follow-Up Note
                      </button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Dispatched Email Outbox Verification */}
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <h3 className="text-sm font-bold text-slate-900">
              Section Warning Email Outbox Log ({outbox.length})
            </h3>
            {outbox.length === 0 ? (
              <p className="text-xs text-slate-500">
                No warning emails have been dispatched for {analytics.courseCode} yet.
              </p>
            ) : (
              <div className="divide-y divide-slate-100">
                {outbox.map((item) => (
                  <div key={item.id} className="py-2.5 flex flex-wrap items-center justify-between gap-2 text-xs">
                    <div>
                      <span className="font-semibold text-slate-800">{item.subject}</span>
                      <span className="text-slate-500 ml-2">to {item.recipientEmail}</span>
                    </div>
                    <span className="px-2 py-0.5 rounded-full bg-emerald-50 text-emerald-700 border border-emerald-200 font-semibold">
                      {item.status}
                    </span>
                  </div>
                ))}
              </div>
            )}
          </div>
        </>
      )}

      {/* Student Detail Modal */}
      {detailStudent && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl max-w-2xl w-full max-h-[90vh] overflow-y-auto shadow-2xl border border-slate-200 p-6 space-y-5">
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-xs font-bold uppercase tracking-wider text-teal-700">
                  Student Academic Trajectory · {analytics?.courseCode}
                </div>
                <h3 className="text-lg font-bold text-slate-900 mt-0.5">
                  {detailStudent.fullName} ({detailStudent.studentRegId})
                </h3>
                <p className="text-xs text-slate-500">{detailStudent.email}</p>
              </div>
              <button
                onClick={() => setDetailStudent(null)}
                className="p-1.5 rounded-lg hover:bg-slate-100 text-slate-500"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="grid grid-cols-3 gap-3 text-center">
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200">
                <div className="text-[11px] text-slate-500 font-semibold">Pre-Final Rank</div>
                <div className="text-lg font-bold text-slate-900 mt-0.5">
                  {detailStudent.rankDisplay || 'N/A'}
                </div>
              </div>
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200">
                <div className="text-[11px] text-slate-500 font-semibold">Pre-Final Standing</div>
                <div className="text-lg font-bold text-slate-900 mt-0.5">
                  {detailStudent.preFinalPercentage != null
                    ? `${detailStudent.preFinalPercentage}% (${detailStudent.estimatedLetterGrade})`
                    : 'N/A'}
                </div>
              </div>
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200">
                <div className="text-[11px] text-slate-500 font-semibold">Attendance</div>
                <div
                  className={`text-lg font-bold mt-0.5 ${
                    detailStudent.attendancePercentage != null &&
                    detailStudent.attendancePercentage < (analytics?.thresholds?.attendanceThreshold ?? 60)
                      ? 'text-rose-700'
                      : 'text-slate-900'
                  }`}
                >
                  {detailStudent.attendancePercentage != null
                    ? `${detailStudent.attendancePercentage}%`
                    : 'N/A'}
                </div>
              </div>
            </div>

            {detailStudent.assessmentTimeline?.length > 0 && (
              <div className="border border-slate-200 rounded-xl p-4">
                <h4 className="text-xs font-bold text-slate-700 uppercase mb-2">
                  Chronological Assessment Trajectory
                </h4>
                <div className="h-44">
                  <Line
                    data={detailLineData}
                    options={{
                      responsive: true,
                      maintainAspectRatio: false,
                      scales: { y: { beginAtZero: true, max: 100 } },
                    }}
                  />
                </div>
              </div>
            )}

            {detailStudent.semesterHistory?.length > 0 && (
              <div className="border border-slate-200 rounded-xl p-4 space-y-2">
                <h4 className="text-xs font-bold text-slate-700 uppercase">
                  Previous Semester Record
                </h4>
                {detailStudent.semesterHistory.map((h, i) => (
                  <div key={i} className="flex items-center justify-between text-xs">
                    <span>
                      {h.semester} — {h.courseCode} ({h.courseTitle})
                    </span>
                    <span className="font-bold text-slate-900">
                      {h.letterGrade} (GPA {h.gradePoint})
                    </span>
                  </div>
                ))}
              </div>
            )}

            <div className="border border-slate-200 rounded-xl p-4 space-y-3 bg-slate-50">
              <div className="text-xs font-bold text-slate-800">
                Rule Assessment: {detailStudent.riskSummary}
              </div>
              <textarea
                rows={2}
                value={customWarningMsg}
                onChange={(e) => setCustomWarningMsg(e.target.value)}
                placeholder="Optional custom warning/advising message to include in email..."
                className="w-full px-3 py-2 text-xs bg-white border border-slate-200 rounded-xl"
              />
              <div className="flex flex-wrap items-center justify-end gap-2">
                {detailStudent.latestAlertId && (
                  <button
                    onClick={async () => {
                      await handleCreateTicket(detailStudent.latestAlertId);
                      setDetailStudent(null);
                    }}
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-slate-200 bg-white hover:bg-slate-100 text-xs font-semibold text-slate-700"
                  >
                    <Ticket className="w-3.5 h-3.5" />
                    Create Counselling Ticket
                  </button>
                )}
                <button
                  onClick={() => handleSendStudentWarning(detailStudent.studentRegId, customWarningMsg)}
                  disabled={busyAction === `student-warn-${detailStudent.studentRegId}`}
                  className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold"
                >
                  <Mail className="w-3.5 h-3.5" />
                  Send Warning Email
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
