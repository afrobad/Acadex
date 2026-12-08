import React, { useEffect, useState } from 'react';
import {
  CalendarClock,
  CheckCircle2,
  Clock,
  Inbox,
  Plus,
  Search,
  Sparkles,
  X,
} from 'lucide-react';
import { api } from '../api/client';

const STATUS_OPTIONS = ['ALL', 'SUBMITTED', 'IN_REVIEW', 'AWAITING_STUDENT', 'APPROVED', 'REJECTED', 'RESCHEDULED', 'CLOSED'];
const CATEGORY_OPTIONS = ['ALL', 'MAKEUP_QUIZ', 'MISSED_MIDTERM', 'ASSIGNMENT_EXTENSION', 'PRESENTATION_RESCHEDULING', 'COUNSELLING'];

export default function RequestsCounsellingView({ notify, onMutated }) {
  const [subTab, setSubTab] = useState('tickets');
  const [allTickets, setAllTickets] = useState([]);
  const [tickets, setTickets] = useState([]);
  const [appointments, setAppointments] = useState([]);
  const [rescheduleValues, setRescheduleValues] = useState({});
  const [aiLoading, setAiLoading] = useState(false);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [categoryFilter, setCategoryFilter] = useState('ALL');
  const [courseFilter, setCourseFilter] = useState('ALL');
  const [search, setSearch] = useState('');

  // + New Ticket Modal
  const [showNewModal, setShowNewModal] = useState(false);
  const [newForm, setNewForm] = useState({
    studentName: '',
    studentRegId: '',
    courseCode: 'SE 331',
    category: 'MAKEUP_QUIZ',
    subject: '',
    description: '',
    supportingDocUrl: '',
    priority: 'MEDIUM',
  });

  // Review / Respond Modal
  const [reviewTicket, setReviewTicket] = useState(null);
  const [reviewForm, setReviewForm] = useState({
    status: 'IN_REVIEW',
    facultyRemark: '',
    aiSuggestedReply: '',
    counsellingSlot: '',
    counsellingRoom: 'AB4-Faculty-308',
  });

  const loadData = async () => {
    try {
      const [all, filtered, appts] = await Promise.all([
        api.getTickets(),
        api.getTickets({ status: statusFilter, category: categoryFilter, search, courseCode: courseFilter }),
        api.getCounsellingAppointments(),
      ]);
      setAllTickets(all);
      setTickets(filtered);
      setAppointments(appts);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  useEffect(() => {
    loadData();
  }, [statusFilter, categoryFilter, courseFilter, search]);

  const openReviewModal = (t) => {
    setReviewTicket(t);
    setReviewForm({
      status: t.status || 'IN_REVIEW',
      facultyRemark: t.facultyRemark || '',
      aiSuggestedReply: t.aiSuggestedReply || '',
      counsellingSlot: t.counsellingSlot || '',
      counsellingRoom: t.counsellingRoom || 'AB4-Faculty-308',
    });
  };

  const handleGenerateDraft = async () => {
    if (!reviewTicket) return;
    setAiLoading(true);
    try {
      const draft = await api.generateTicketAiDraft(reviewTicket.id);
      setReviewForm((prev) => ({ ...prev, aiSuggestedReply: draft.aiSuggestedReply || '' }));
      notify('AI-generated draft is ready for review.');
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setAiLoading(false);
    }
  };

  const openAttachment = async (id) => {
    try { const url = await api.getTicketAttachment(id); window.open(url, '_blank', 'noopener,noreferrer'); }
    catch (e) { notify(e.message, 'error'); }
  };

  const handleSaveReview = async (targetStatusOverride = null) => {
    if (!reviewTicket) return;
    const statusToSave = (targetStatusOverride || reviewForm.status) === 'PENDING' ? 'SUBMITTED' : (targetStatusOverride || reviewForm.status);
    if (statusToSave === 'REJECTED' && !reviewForm.facultyRemark.trim()) {
      notify('Write a reason before rejecting this request.', 'error');
      return;
    }
    try {
      let current = reviewTicket.status;
      if (current === 'PENDING') current = 'SUBMITTED';
      if (current === 'SUBMITTED' && !['IN_REVIEW'].includes(statusToSave)) {
        await api.decideTicket(reviewTicket.id, { status: 'IN_REVIEW', facultyRemark: reviewForm.facultyRemark });
        current = 'IN_REVIEW';
      }
      if (current !== statusToSave) {
        await api.decideTicket(reviewTicket.id, { status: statusToSave, reason: reviewForm.facultyRemark, facultyRemark: reviewForm.facultyRemark, aiSuggestedReply: reviewForm.aiSuggestedReply });
      }
      setReviewTicket(null);
      await loadData();
      onMutated?.();
      notify(`Updated ${reviewTicket.ticketCode} (${statusToSave})`);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleBookCounselling = async () => {
    if (!reviewTicket) return;
    const match = reviewForm.counsellingSlot.trim().match(/^(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})/);
    if (!match) { notify('Enter the appointment start as YYYY-MM-DD HH:mm.', 'error'); return; }
    try {
      if (reviewTicket.status === 'SUBMITTED') await api.decideTicket(reviewTicket.id, { status: 'IN_REVIEW' });
      await api.createCounsellingAppointment({
        ticketId: reviewTicket.id,
        scheduledAt: `${match[1]}T${match[2]}:00`,
        durationMinutes: 30,
        room: reviewForm.counsellingRoom,
        roomOrLink: reviewForm.counsellingRoom,
        notes: reviewForm.facultyRemark,
      });
      setReviewTicket(null); await loadData(); notify('Counselling appointment requested. Confirm it from the calendar.');
    } catch (e) { notify(e.message, 'error'); }
  };

  const handleAppointmentStatus = async (appointment, status) => {
    try { await api.updateCounselling(appointment.id, { status }); await loadData(); notify(`Appointment ${status.toLowerCase()}.`); }
    catch (e) { notify(e.message, 'error'); }
  };

  const handleReschedule = async (appointment) => {
    const value = rescheduleValues[appointment.id];
    if (!value) { notify('Choose a new appointment time first.', 'error'); return; }
    try {
      await api.updateCounselling(appointment.id, { scheduledAt: `${value}:00`, durationMinutes: appointment.durationMinutes || 30 });
      await loadData(); notify('Appointment rescheduled.');
    } catch (e) { notify(e.message, 'error'); }
  };

  const handleCreateTicket = async (e) => {
    e.preventDefault();
    try {
      await api.createTicket(newForm);
      setShowNewModal(false);
      setNewForm({
        studentName: '',
        studentRegId: '',
        courseCode: 'SE 331',
        category: 'MAKEUP_QUIZ',
        subject: '',
        description: '',
        supportingDocUrl: '',
        priority: 'MEDIUM',
      });
      await loadData();
      onMutated?.();
      notify('New ticket created');
    } catch (err) {
      notify(err.message, 'error');
    }
  };

  const pendingCount = allTickets.filter((t) => t.status === 'SUBMITTED' || t.status === 'PENDING' || t.status === 'AWAITING_STUDENT').length;
  const inReviewCount = allTickets.filter((t) => t.status === 'IN_REVIEW').length;
  const resolvedCount = allTickets.filter((t) => ['APPROVED', 'REJECTED', 'RESCHEDULED', 'CLOSED'].includes(t.status)).length;
  const totalCount = allTickets.length;

  const statusPill = (s) => {
    if (s === 'PENDING' || s === 'SUBMITTED' || s === 'AWAITING_STUDENT') return 'bg-amber-50 text-amber-800 border-amber-200';
    if (s === 'IN_REVIEW' || s === 'RESCHEDULED') return 'bg-sky-50 text-sky-800 border-sky-200';
    if (s === 'APPROVED') return 'bg-emerald-50 text-emerald-800 border-emerald-200';
    return 'bg-rose-50 text-rose-800 border-rose-200';
  };

  return (
    <div className="space-y-5">
      {/* Sub-tabs */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="inline-flex bg-white border border-slate-200 rounded-xl p-1 shadow-sm">
          <button
            onClick={() => setSubTab('tickets')}
            className={`px-4 py-2 rounded-lg text-xs font-semibold transition ${
              subTab === 'tickets' ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
            }`}
          >
            Support Tickets &amp; Requests
          </button>
          <button
            onClick={() => setSubTab('counselling')}
            className={`px-4 py-2 rounded-lg text-xs font-semibold transition flex items-center gap-1.5 ${
              subTab === 'counselling' ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
            }`}
          >
            <CalendarClock className="w-3.5 h-3.5" />
            Counselling &amp; Appointments ({appointments.length})
          </button>
        </div>

        <button
          onClick={() => setShowNewModal(true)}
          className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold shadow-sm transition"
        >
          <Plus className="w-4 h-4 text-emerald-300" />
          + New Ticket
        </button>
      </div>

      {/* 4 KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        <KpiCard label="PENDING TICKETS" value={pendingCount} accent="amber" icon={Clock} />
        <KpiCard label="IN REVIEW" value={inReviewCount} accent="sky" icon={Inbox} />
        <KpiCard label="RESOLVED TICKETS" value={resolvedCount} accent="emerald" icon={CheckCircle2} />
        <KpiCard label="TOTAL INQUIRIES" value={totalCount} accent="slate" icon={CalendarClock} />
      </div>

      {subTab === 'tickets' ? (
        <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
          {/* Filters Bar */}
          <div className="p-4 border-b border-slate-100 flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-2">
              <select
                value={statusFilter}
                onChange={(e) => setStatusFilter(e.target.value)}
                className="px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
              >
                {STATUS_OPTIONS.map((s) => (
                  <option key={s} value={s}>Status: {s}</option>
                ))}
              </select>
              <select
                value={categoryFilter}
                onChange={(e) => setCategoryFilter(e.target.value)}
                className="px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
              >
                {CATEGORY_OPTIONS.map((c) => (
                  <option key={c} value={c}>Category: {c}</option>
                ))}
              </select>
              <select value={courseFilter} onChange={(e) => setCourseFilter(e.target.value)} className="px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50">
                <option value="ALL">Course: All</option>
                {[...new Set(allTickets.map(t => t.courseCode).filter(Boolean))].sort().map(code => <option key={code} value={code}>Course: {code}</option>)}
              </select>
            </div>
            <div className="relative">
              <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
              <input
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search code, student ID, subject..."
                className="pl-9 pr-3 py-2 text-xs rounded-xl border border-slate-200 w-64"
              />
            </div>
          </div>

          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-slate-50 border-b border-slate-200 text-[11px] uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-4 py-3">Code</th>
                  <th className="px-4 py-3">Student</th>
                  <th className="px-3 py-3">Course</th>
                  <th className="px-3 py-3">Category</th>
                  <th className="px-4 py-3">Subject &amp; Remark</th>
                  <th className="px-3 py-3 text-center">Status</th>
                  <th className="px-4 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {tickets.map((t) => (
                  <tr key={t.id} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3 font-mono text-xs font-semibold text-emerald-800">{t.ticketCode}</td>
                    <td className="px-4 py-3">
                      <div className="font-semibold text-slate-900 text-xs">{t.studentName}</div>
                      <div className="font-mono text-[11px] text-slate-500">{t.studentRegId}</div>
                    </td>
                    <td className="px-3 py-3 text-xs font-medium text-slate-700">{t.courseCode || '—'}</td>
                    <td className="px-3 py-3 text-[11px] font-semibold text-slate-600">{t.category}</td>
                    <td className="px-4 py-3">
                      <div className="font-medium text-slate-900 text-xs">{t.subject}</div>
                      {t.counsellingSlot && (
                        <div className="text-[11px] text-sky-700 font-medium mt-0.5">
                          Counselling: {t.counsellingSlot} ({t.counsellingRoom})
                        </div>
                      )}
                      {t.facultyRemark && (
                        <div className="text-[11px] text-slate-500 mt-0.5 truncate max-w-xs">{t.facultyRemark}</div>
                      )}
                    </td>
                    <td className="px-3 py-3 text-center">
                      <span className={`inline-flex px-2.5 py-0.5 rounded-full text-[11px] font-bold border ${statusPill(t.status)}`}>
                        {t.status}
                      </span>
                    </td>
                    <td className="px-4 py-3 text-right">
                      <button
                        onClick={() => openReviewModal(t)}
                        className="px-3 py-1.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold transition"
                      >
                        Review / Respond
                      </button>
                    </td>
                  </tr>
                ))}
                {tickets.length === 0 && (
                  <tr>
                    <td colSpan={7} className="px-4 py-10 text-center text-xs text-slate-400">
                      No tickets match the current filter criteria.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
        <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
          <div className="px-5 py-4 border-b border-slate-100 flex items-center justify-between">
            <div>
              <h3 className="text-base font-bold text-slate-900">Synced Counselling Appointments</h3>
              <p className="text-xs text-slate-500">Automatically synced from ticket bookings in MySQL `counselling_appointments`</p>
            </div>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-slate-50 border-b border-slate-200 text-[11px] uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-4 py-3">Student</th>
                  <th className="px-3 py-3">Course</th>
                  <th className="px-4 py-3">Appointment Slot</th>
                  <th className="px-3 py-3">Room</th>
                  <th className="px-4 py-3">Notes</th>
                  <th className="px-3 py-3 text-center">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {appointments.map((a) => (
                  <tr key={a.id} className="hover:bg-slate-50/70">
                    <td className="px-4 py-3">
                      <div className="font-semibold text-xs text-slate-900">{a.studentName}</div>
                      <div className="font-mono text-[11px] text-slate-500">{a.studentRegId}</div>
                    </td>
                    <td className="px-3 py-3 text-xs font-medium text-slate-700">{a.courseCode || '—'}</td>
                    <td className="px-4 py-3 font-mono text-xs font-semibold text-emerald-800">{a.appointmentSlot}</td>
                    <td className="px-3 py-3 text-xs text-slate-700">{a.room}</td>
                    <td className="px-4 py-3 text-xs text-slate-600">{a.notes}</td>
                    <td className="px-3 py-3 text-center">
                      <span className="inline-flex px-2.5 py-0.5 rounded-full text-[11px] font-bold bg-sky-50 text-sky-800 border border-sky-200">
                        {a.status}
                      </span>
                      {a.status === 'REQUESTED' && <div className="mt-2 flex gap-1 justify-center"><button onClick={() => handleAppointmentStatus(a, 'CONFIRMED')} className="px-2 py-1 rounded bg-emerald-600 text-white text-[10px]">Confirm</button><button onClick={() => handleAppointmentStatus(a, 'CANCELLED')} className="px-2 py-1 rounded border text-[10px]">Cancel</button></div>}
                      {a.status === 'CONFIRMED' && <div className="mt-2 flex flex-wrap gap-1 justify-center"><button onClick={() => handleAppointmentStatus(a, 'COMPLETED')} className="px-2 py-1 rounded bg-[#0b2926] text-white text-[10px]">Complete</button><button onClick={() => handleAppointmentStatus(a, 'CANCELLED')} className="px-2 py-1 rounded border text-[10px]">Cancel</button><input type="datetime-local" value={rescheduleValues[a.id] || ''} onChange={e => setRescheduleValues({ ...rescheduleValues, [a.id]: e.target.value })} className="px-1 py-1 border rounded text-[10px]"/><button onClick={() => handleReschedule(a)} className="px-2 py-1 rounded border text-[10px]">Reschedule</button></div>}
                    </td>
                  </tr>
                ))}
                {appointments.length === 0 && (
                  <tr>
                    <td colSpan={6} className="px-4 py-10 text-center text-xs text-slate-400">
                      No counselling appointments scheduled yet.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* + New Ticket Modal */}
      {showNewModal && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <form
            onSubmit={handleCreateTicket}
            className="bg-white rounded-2xl border border-slate-200 shadow-xl w-full max-w-lg p-6 space-y-4"
          >
            <div className="flex items-center justify-between pb-2 border-b border-slate-100">
              <h3 className="text-base font-bold text-slate-900">Create Support Ticket</h3>
              <button type="button" onClick={() => setShowNewModal(false)} className="text-slate-400 hover:text-slate-700">
                <X className="w-5 h-5" />
              </button>
            </div>
            <div className="grid grid-cols-2 gap-3">
              <input
                required
                placeholder="Student Name"
                value={newForm.studentName}
                onChange={(e) => setNewForm({ ...newForm, studentName: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <input
                required
                placeholder="Student ID (e.g. 241-35-459)"
                value={newForm.studentRegId}
                onChange={(e) => setNewForm({ ...newForm, studentRegId: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <input
                placeholder="Course Code (e.g. SE 331)"
                value={newForm.courseCode}
                onChange={(e) => setNewForm({ ...newForm, courseCode: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <select
                value={newForm.category}
                onChange={(e) => setNewForm({ ...newForm, category: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              >
                {CATEGORY_OPTIONS.filter((c) => c !== 'ALL').map((c) => (
                  <option key={c} value={c}>{c}</option>
                ))}
              </select>
              <input
                required
                placeholder="Subject"
                value={newForm.subject}
                onChange={(e) => setNewForm({ ...newForm, subject: e.target.value })}
                className="col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <input
                placeholder="Supporting Document URL (optional)"
                value={newForm.supportingDocUrl}
                onChange={(e) => setNewForm({ ...newForm, supportingDocUrl: e.target.value })}
                className="col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <textarea
                required
                rows={3}
                placeholder="Request details..."
                value={newForm.description}
                onChange={(e) => setNewForm({ ...newForm, description: e.target.value })}
                className="col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
            </div>
            <div className="flex justify-end gap-2 pt-2">
              <button type="button" onClick={() => setShowNewModal(false)} className="px-4 py-2 text-xs rounded-xl border border-slate-200">
                Cancel
              </button>
              <button type="submit" className="px-4 py-2 text-xs font-semibold rounded-xl bg-[#0b2926] text-white">
                Create Ticket
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Review / Respond Modal */}
      {reviewTicket && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl border border-slate-200 shadow-xl w-full max-w-2xl p-6 space-y-4 max-h-[90vh] overflow-y-auto">
            <div className="flex items-start justify-between pb-3 border-b border-slate-100">
              <div>
                <span className="font-mono text-xs font-bold text-emerald-800 bg-emerald-50 px-2 py-0.5 rounded">
                  {reviewTicket.ticketCode}
                </span>
                <h3 className="text-base font-bold text-slate-900 mt-1">{reviewTicket.subject}</h3>
                <p className="text-xs text-slate-500">
                  {reviewTicket.studentName} ({reviewTicket.studentRegId}) • {reviewTicket.courseCode} • {reviewTicket.category}
                </p>
              </div>
              <button onClick={() => setReviewTicket(null)} className="text-slate-400 hover:text-slate-700">
                <X className="w-5 h-5" />
              </button>
            </div>

            <div className="p-3.5 rounded-xl bg-slate-50 border border-slate-100 text-xs text-slate-700 space-y-1.5">
              <p>{reviewTicket.description}</p>
              {reviewTicket.supportingDocUrl && (
                <a href={reviewTicket.supportingDocUrl} target="_blank" rel="noreferrer" className="text-emerald-700 font-medium">Supporting Doc: {reviewTicket.supportingDocUrl}</a>
              )}
              {reviewTicket.attachmentPath && <button onClick={() => openAttachment(reviewTicket.id)} className="text-emerald-700 font-semibold underline">Preview attached document</button>}
            </div>

            <div className="space-y-3">
              <div>
                <label className="block text-xs font-bold text-slate-700 mb-1">Faculty Remark</label>
                <textarea
                  rows={2}
                  value={reviewForm.facultyRemark}
                  onChange={(e) => setReviewForm({ ...reviewForm, facultyRemark: e.target.value })}
                  placeholder="Enter decision remark or feedback for student..."
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200"
                />
              </div>

              <div>
                <div className="flex items-center justify-between mb-1">
                  <label className="text-xs font-bold text-slate-700">AI-generated draft</label>
                  <button
                    type="button"
                    onClick={handleGenerateDraft}
                    disabled={aiLoading}
                    className="inline-flex items-center gap-1 text-xs font-semibold text-emerald-700 hover:text-emerald-900"
                  >
                    <Sparkles className="w-3.5 h-3.5" />
                    {aiLoading ? 'Processing with AI...' : 'Generate AI Draft Reply'}
                  </button>
                </div>
                <textarea
                  rows={2}
                  value={reviewForm.aiSuggestedReply}
                  onChange={(e) => setReviewForm({ ...reviewForm, aiSuggestedReply: e.target.value })}
                  placeholder="Review and edit the draft before using it, or write a response..."
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 bg-emerald-50/30"
                />
              </div>

              <div className="p-3.5 rounded-xl bg-sky-50/70 border border-sky-200 grid grid-cols-1 sm:grid-cols-2 gap-3">
                <div>
                  <label className="block text-[11px] font-bold text-sky-900 mb-1">Counselling Slot (Optional)</label>
                  <input
                    value={reviewForm.counsellingSlot}
                    onChange={(e) => setReviewForm({ ...reviewForm, counsellingSlot: e.target.value })}
                    placeholder="e.g. 2026-12-16 14:30-15:00"
                    className="w-full px-3 py-1.5 text-xs rounded-lg border border-sky-200 bg-white"
                  />
                </div>
                <div>
                  <label className="block text-[11px] font-bold text-sky-900 mb-1">Counselling Room</label>
                  <input
                    value={reviewForm.counsellingRoom}
                    onChange={(e) => setReviewForm({ ...reviewForm, counsellingRoom: e.target.value })}
                    className="w-full px-3 py-1.5 text-xs rounded-lg border border-sky-200 bg-white"
                  />
                </div>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 pt-3 border-t border-slate-100">
              <div className="flex flex-wrap gap-2">
                <button
                  onClick={() => handleSaveReview('APPROVED')}
                  className="px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold"
                >
                  Approve
                </button>
                <button
                  onClick={() => handleSaveReview('REJECTED')}
                  className="px-3 py-1.5 rounded-xl bg-rose-600 hover:bg-rose-700 text-white text-xs font-semibold"
                >
                  Reject
                </button>
                <button
                  onClick={() => handleSaveReview('AWAITING_STUDENT')}
                  className="px-3 py-1.5 rounded-xl border border-amber-300 bg-amber-50 text-amber-800 text-xs font-semibold"
                >
                  Awaiting Student
                </button>
                <button
                  onClick={() => handleSaveReview('IN_REVIEW')}
                  className="px-3 py-1.5 rounded-xl border border-slate-200 text-slate-700 text-xs font-semibold"
                >
                  In Review
                </button>
              </div>

              {reviewForm.counsellingSlot.trim() && (
                <button
                  onClick={handleBookCounselling}
                  className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-xl bg-[#0b2926] text-white text-xs font-semibold"
                >
                  <CalendarClock className="w-3.5 h-3.5 text-emerald-300" />
                  Request Counselling Slot
                </button>
              )}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function KpiCard({ label, value, accent, icon: Icon }) {
  const styles = {
    amber: 'bg-amber-50 text-amber-700 border-amber-100',
    sky: 'bg-sky-50 text-sky-700 border-sky-100',
    emerald: 'bg-emerald-50 text-emerald-700 border-emerald-100',
    slate: 'bg-slate-100 text-slate-700 border-slate-200',
  };
  return (
    <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
      <div className="flex items-center justify-between mb-2">
        <span className="text-[11px] font-bold tracking-wider text-slate-400">{label}</span>
        <span className={`w-8 h-8 rounded-xl border flex items-center justify-center ${styles[accent]}`}>
          <Icon className="w-4 h-4" />
        </span>
      </div>
      <div className="text-2xl font-bold text-slate-900">{value}</div>
    </div>
  );
}
