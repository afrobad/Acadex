import React, { useEffect, useState } from 'react';
import { AlertTriangle, BookOpen, CheckCircle2, Inbox, Plus } from 'lucide-react';
import { api } from '../api/client';
import { EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

export default function StudentDashboardView({ notify }) {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [showTicketForm, setShowTicketForm] = useState(false);
  const [ticketForm, setTicketForm] = useState({
    courseCode: 'SE 331',
    category: 'COUNSELLING',
    subject: '',
    description: '',
  });

  const load = async () => {
    setLoading(true);
    setError('');
    try {
      const res = await api.getStudentDashboard();
      setData(res);
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load();
  }, []);

  const handleSubmitTicket = async (e) => {
    e.preventDefault();
    if (!data?.student) return;
    try {
      await api.createTicket({
        studentName: data.student.fullName,
        studentRegId: data.student.studentId,
        courseCode: ticketForm.courseCode,
        category: ticketForm.category,
        subject: ticketForm.subject,
        description: ticketForm.description,
        priority: 'MEDIUM',
      });
      setShowTicketForm(false);
      setTicketForm({ courseCode: 'SE 331', category: 'COUNSELLING', subject: '', description: '' });
      await load();
      notify('Ticket submitted to faculty');
    } catch (err) {
      notify(err.message, 'error');
    }
  };

  if (loading) return <LoadingState message="Loading your Student Portal dashboard..." />;

  const enrolled = data?.enrolledCourses || [];
  const alerts = data?.alerts || [];
  const tickets = data?.tickets || [];
  const att = data?.attendanceSummary || { totalClasses: 0, presentCount: 0, attendancePct: 100 };

  return (
    <div className="space-y-6">
      <ErrorBanner message={error} onDismiss={() => setError('')} />

      {/* Student Identity & KPI Summary */}
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-bold text-slate-900">
            Student Portal — {data?.student?.fullName}
          </h2>
          <p className="text-xs text-slate-500">
            ID: <span className="font-mono font-semibold">{data?.student?.studentId}</span> • {data?.student?.batch} • Section {data?.student?.section} • {data?.student?.department}
          </p>
        </div>
        <button
          onClick={() => setShowTicketForm(!showTicketForm)}
          className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold"
        >
          <Plus className="w-4 h-4 text-emerald-300" />
          Submit Academic Ticket
        </button>
      </div>

      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
          <div className="flex items-center justify-between text-xs font-bold text-slate-400 mb-1">
            <span>ENROLLED COURSES</span>
            <BookOpen className="w-4 h-4 text-emerald-700" />
          </div>
          <div className="text-2xl font-bold text-slate-900">{enrolled.length}</div>
        </div>
        <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
          <div className="flex items-center justify-between text-xs font-bold text-slate-400 mb-1">
            <span>OVERALL ATTENDANCE</span>
            <CheckCircle2 className="w-4 h-4 text-emerald-700" />
          </div>
          <div className="text-2xl font-bold text-slate-900">{att.attendancePct}%</div>
          <div className="text-[11px] text-slate-400">{att.presentCount}/{att.totalClasses} recorded classes</div>
        </div>
        <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
          <div className="flex items-center justify-between text-xs font-bold text-slate-400 mb-1">
            <span>EARLY WARNING ALERTS</span>
            <AlertTriangle className="w-4 h-4 text-amber-600" />
          </div>
          <div className="text-2xl font-bold text-slate-900">{alerts.length}</div>
        </div>
      </div>

      {showTicketForm && (
        <form onSubmit={handleSubmitTicket} className="bg-white border border-emerald-200 rounded-2xl p-5 shadow-sm grid grid-cols-1 md:grid-cols-3 gap-3">
          <input
            value={ticketForm.courseCode}
            onChange={(e) => setTicketForm({ ...ticketForm, courseCode: e.target.value })}
            placeholder="Course Code (e.g. SE 331)"
            className="px-3 py-2 text-xs rounded-xl border border-slate-200"
          />
          <select
            value={ticketForm.category}
            onChange={(e) => setTicketForm({ ...ticketForm, category: e.target.value })}
            className="px-3 py-2 text-xs rounded-xl border border-slate-200"
          >
            <option value="COUNSELLING">COUNSELLING</option>
            <option value="MAKEUP_QUIZ">MAKEUP_QUIZ</option>
            <option value="MISSED_MIDTERM">MISSED_MIDTERM</option>
            <option value="ASSIGNMENT_EXTENSION">ASSIGNMENT_EXTENSION</option>
          </select>
          <input
            required
            value={ticketForm.subject}
            onChange={(e) => setTicketForm({ ...ticketForm, subject: e.target.value })}
            placeholder="Ticket Subject"
            className="px-3 py-2 text-xs rounded-xl border border-slate-200"
          />
          <textarea
            required
            rows={2}
            value={ticketForm.description}
            onChange={(e) => setTicketForm({ ...ticketForm, description: e.target.value })}
            placeholder="Describe your request..."
            className="md:col-span-3 px-3 py-2 text-xs rounded-xl border border-slate-200"
          />
          <div className="md:col-span-3 flex justify-end gap-2">
            <button type="button" onClick={() => setShowTicketForm(false)} className="px-3 py-1.5 text-xs rounded-xl border border-slate-200">Cancel</button>
            <button type="submit" className="px-4 py-1.5 text-xs font-semibold rounded-xl bg-[#0b2926] text-white">Submit Ticket</button>
          </div>
        </form>
      )}

      {/* Enrolled Courses Table */}
      <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
        <div className="px-5 py-4 border-b border-slate-100">
          <h3 className="text-base font-bold text-slate-900">Enrolled Sections, Attendance &amp; Marks</h3>
        </div>
        {enrolled.length === 0 ? (
          <div className="p-6">
            <EmptyState
              title="No enrolled courses yet"
              subtitle="Ask your Department Admin to assign you to a course section from the Admin Panel."
            />
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase">
                <tr>
                  <th className="px-4 py-3">Course</th>
                  <th className="px-3 py-3">Section &amp; Room</th>
                  <th className="px-3 py-3">Faculty</th>
                  <th className="px-3 py-3 text-center">Attendance</th>
                  <th className="px-3 py-3 text-center">Total Marks</th>
                  <th className="px-3 py-3 text-center">Grade</th>
                  <th className="px-3 py-3 text-center">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {enrolled.map((c) => (
                  <tr key={c.enrollmentId} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3">
                      <div className="font-bold text-slate-900">{c.courseCode} — {c.courseTitle}</div>
                      <div className="text-[11px] text-slate-400">{c.semester} • {c.courseType}</div>
                    </td>
                    <td className="px-3 py-3 font-medium text-slate-700">{c.sectionName} • {c.room || 'TBA'}</td>
                    <td className="px-3 py-3 text-slate-700">{c.facultyName}</td>
                    <td className="px-3 py-3 text-center font-semibold text-slate-800">{c.attendancePct}%</td>
                    <td className="px-3 py-3 text-center font-bold text-slate-900">{c.totalMarks ?? 'Pending'}</td>
                    <td className="px-3 py-3 text-center">
                      <span className="px-2 py-0.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-800 font-bold">
                        {c.letterGrade} ({c.gradePoint})
                      </span>
                    </td>
                    <td className="px-3 py-3 text-center font-semibold text-slate-600">{c.enrollmentStatus}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>

      {/* Early Warning Alerts + My Tickets */}
      <div className="grid grid-cols-1 lg:grid-cols-2 gap-5">
        <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
          <h3 className="text-sm font-bold text-slate-900 flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-600" /> Early Warning Alerts
          </h3>
          {alerts.length === 0 ? (
            <p className="text-xs text-slate-400 py-4">No active early warning alerts on your record.</p>
          ) : (
            alerts.map((a) => (
              <div key={a.id} className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs space-y-1">
                <div className="font-bold text-amber-900">{a.alertType} ({a.severity})</div>
                <div className="text-amber-800">{a.message}</div>
              </div>
            ))
          )}
        </div>

        <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
          <h3 className="text-sm font-bold text-slate-900 flex items-center gap-2">
            <Inbox className="w-4 h-4 text-emerald-700" /> My Academic Tickets
          </h3>
          {tickets.length === 0 ? (
            <p className="text-xs text-slate-400 py-4">You have not submitted any tickets yet.</p>
          ) : (
            tickets.map((t) => (
              <div key={t.id} className="p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs space-y-1">
                <div className="flex items-center justify-between">
                  <span className="font-mono font-bold text-emerald-800">{t.ticketCode}</span>
                  <span className="px-2 py-0.5 rounded-full bg-white border border-slate-200 font-bold">{t.status}</span>
                </div>
                <div className="font-semibold text-slate-900">{t.subject}</div>
                {t.counsellingSlot && <div className="text-sky-700">Counselling: {t.counsellingSlot} ({t.counsellingRoom})</div>}
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}
