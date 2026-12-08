import React, { useEffect, useState } from 'react';
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Bot,
  Calendar,
  CheckCircle2,
  Clock,
  Plus,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { api } from '../api/client';
import { ErrorBanner, LoadingState } from './ui/SharedUI';

const COLUMNS = [
  { id: 'TO_DO', label: 'To Do', badge: 'bg-amber-50 text-amber-800 border-amber-200' },
  { id: 'IN_PROGRESS', label: 'In Progress', badge: 'bg-sky-50 text-sky-800 border-sky-200' },
  { id: 'DONE', label: 'Done', badge: 'bg-emerald-50 text-emerald-800 border-emerald-200' },
];

const DAYS = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'SATURDAY'];

function isTaskOverdue(t) {
  if (!t?.dueDate || t.status === 'DONE') return false;
  const today = new Date().toISOString().slice(0, 10);
  return t.dueDate < today;
}

export default function TasksScheduleView({ notify, onMutated }) {
  const [subTab, setSubTab] = useState('tasks');
  const [tasks, setTasks] = useState([]);
  const [loadingTasks, setLoadingTasks] = useState(true);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [priorityFilter, setPriorityFilter] = useState('ALL');
  const [overdueOnly, setOverdueOnly] = useState(false);

  const [noticeText, setNoticeText] = useState('');
  const [proposals, setProposals] = useState([]);
  const [extracting, setExtracting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [aiBanner, setAiBanner] = useState('');

  const [taskForm, setTaskForm] = useState({
    title: '',
    courseCode: 'SE 331',
    priority: 'HIGH',
    dueDate: '2026-12-18',
    eventStart: '',
    eventEnd: '',
  });

  const [scheduleFeed, setScheduleFeed] = useState({ tasks: [], overdueCount: 0, appointments: [], calendarIntegrationEnabled: false });
  const [slots, setSlots] = useState([]);
  const [freeDay, setFreeDay] = useState('TUESDAY');
  const [freeSlots, setFreeSlots] = useState([]);
  const [slotForm, setSlotForm] = useState({
    dayOfWeek: 'THURSDAY',
    startTime: '14:30',
    endTime: '16:00',
    courseCode: '',
    title: 'Student Counselling Hours',
    slotType: 'OFFICE_HOURS',
    room: 'AB4-Faculty-308',
  });

  const loadTasks = async () => {
    setLoadingTasks(true);
    try {
      const list = await api.getTasks({ status: statusFilter, priority: priorityFilter, overdue: overdueOnly });
      setTasks(list);
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setLoadingTasks(false);
    }
  };

  const loadSchedule = async () => {
    try {
      const [s, f, feed] = await Promise.all([
        api.getSchedule('ALL'),
        api.getFreeSlots(freeDay),
        api.getTasksSchedule(),
      ]);
      setSlots(s);
      setFreeSlots(f.freeSlots || []);
      setScheduleFeed(feed);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  useEffect(() => {
    loadTasks();
  }, [statusFilter, priorityFilter, overdueOnly]);

  useEffect(() => {
    loadSchedule();
  }, [freeDay]);

  const handleExtract = async () => {
    if (!noticeText.trim() || extracting) return;
    setExtracting(true);
    setAiBanner('');
    try {
      const extracted = await api.extractTasks({ text: noticeText });
      const mapped = extracted.map((p, idx) => ({
        ...p,
        _id: idx,
        selected: true,
        eventStart: p.eventStart || '',
        eventEnd: p.eventEnd || '',
      }));
      setProposals(mapped);
      const notice = extracted[0]?.aiNotice;
      if (notice) setAiBanner(notice);
      notify(`Extracted ${mapped.length} AI-generated draft proposal(s) for review`);
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setExtracting(false);
    }
  };

  const handleConfirmProposals = async () => {
    const selected = proposals
      .filter((p) => p.selected)
      .map(({ _id, selected: _s, label: _l, aiProvider: _ap, fallbackUsed: _fb, aiNotice: _an, ...rest }) => ({
        ...rest,
        eventStart: rest.eventStart ? rest.eventStart : null,
        eventEnd: rest.eventEnd ? rest.eventEnd : null,
      }));
    if (selected.length === 0 || confirming) return;
    setConfirming(true);
    try {
      const res = await api.confirmTasks(selected, true);
      setProposals([]);
      setNoticeText('');
      setAiBanner('');
      await Promise.all([loadTasks(), loadSchedule()]);
      onMutated?.();
      notify(`Confirmed ${res.savedCount} task(s). ${res.calendarMessage || ''}`);
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setConfirming(false);
    }
  };

  const handleCreateTask = async (e) => {
    e.preventDefault();
    if (!taskForm.title.trim()) return;
    try {
      await api.createTask({
        title: taskForm.title,
        courseCode: taskForm.courseCode,
        priority: taskForm.priority,
        dueDate: taskForm.dueDate || null,
        eventStart: taskForm.eventStart ? taskForm.eventStart : null,
        eventEnd: taskForm.eventEnd ? taskForm.eventEnd : null,
        status: 'TO_DO',
        source: 'MANUAL',
      });
      setTaskForm({ ...taskForm, title: '', eventStart: '', eventEnd: '' });
      await Promise.all([loadTasks(), loadSchedule()]);
      onMutated?.();
      notify('Task added to TO_DO');
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const moveTask = async (id, status) => {
    try {
      await api.patchTask(id, { status });
      await Promise.all([loadTasks(), loadSchedule()]);
      onMutated?.();
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const deleteTask = async (id) => {
    try {
      await api.deleteTask(id);
      await Promise.all([loadTasks(), loadSchedule()]);
      onMutated?.();
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleAddSlot = async (e) => {
    e.preventDefault();
    try {
      await api.createScheduleSlot(slotForm);
      await loadSchedule();
      onMutated?.();
      notify('Routine slot added');
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleDeleteSlot = async (id) => {
    try {
      await api.deleteScheduleSlot(id);
      await loadSchedule();
      onMutated?.();
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="inline-flex bg-white border border-slate-200 rounded-xl p-1 shadow-sm">
          <button
            onClick={() => setSubTab('tasks')}
            className={`px-4 py-2 rounded-lg text-xs font-semibold transition ${
              subTab === 'tasks' ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
            }`}
          >
            AI Task Extractor &amp; Kanban
          </button>
          <button
            onClick={() => setSubTab('schedule')}
            className={`px-4 py-2 rounded-lg text-xs font-semibold transition ${
              subTab === 'schedule' ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
            }`}
          >
            Schedule Calendar &amp; Deadlines ({scheduleFeed.tasks?.length || 0})
          </button>
        </div>

        {scheduleFeed.overdueCount > 0 && (
          <div className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-rose-50 border border-rose-200 text-rose-800 text-xs font-semibold">
            <AlertTriangle className="w-3.5 h-3.5 text-rose-600" />
            {scheduleFeed.overdueCount} Overdue Task(s)
          </div>
        )}
      </div>

      {subTab === 'tasks' ? (
        <div className="space-y-5">
          {/* AI Notice & Email Task Extractor */}
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
                  <Sparkles className="w-4 h-4 text-emerald-700" />
                  Extract Tasks from Notice / Email
                </h2>
                <p className="text-xs text-slate-500">
                  Resolves deadlines deterministically and generates editable AI drafts — nothing saves to MySQL until confirmed.
                </p>
              </div>
              <button
                type="button"
                onClick={() =>
                  setNoticeText(
                    'Urgent: Submit SE 331 CO-PO attainment report by next Thursday.\nMandatory SWE exam moderation meeting for SE 332 on 2026-12-16 10:00 AM - 11:30 AM.'
                  )
                }
                className="text-xs font-semibold text-emerald-700 hover:text-emerald-900"
              >
                Insert Sample Notice
              </button>
            </div>

            <textarea
              rows={3}
              value={noticeText}
              onChange={(e) => setNoticeText(e.target.value)}
              placeholder="Paste academic circular, committee email, or notice text..."
              className="w-full px-3.5 py-2.5 text-xs rounded-xl border border-slate-200"
            />

            <div className="flex items-center justify-between gap-3">
              {extracting ? (
                <span className="inline-flex items-center gap-2 text-xs font-semibold text-emerald-800 bg-emerald-50 border border-emerald-200 px-3 py-1.5 rounded-xl">
                  <Bot className="w-4 h-4 animate-pulse" />
                  Processing with AI...
                </span>
              ) : (
                <span className="text-[11px] text-slate-400">
                  Supports relative &amp; explicit dates (tomorrow, next Thursday, 20 Nov, ISO dates) and time ranges.
                </span>
              )}
              <button
                type="button"
                disabled={extracting || !noticeText.trim()}
                onClick={handleExtract}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold"
              >
                <Bot className="w-4 h-4 text-emerald-300" />
                {extracting ? 'Processing with AI...' : 'Extract Reviewable Proposals'}
              </button>
            </div>

            {aiBanner && <ErrorBanner message={aiBanner} onDismiss={() => setAiBanner('')} />}

            {proposals.length > 0 && (
              <div className="p-4 rounded-xl bg-emerald-50/70 border border-emerald-200 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="px-2 py-0.5 rounded-full bg-amber-100 border border-amber-300 text-amber-900 text-[10px] font-bold uppercase">
                      AI-generated draft
                    </span>
                    <span className="text-xs font-bold text-emerald-950">
                      Review &amp; Edit Proposals ({proposals.filter((p) => p.selected).length}/{proposals.length})
                    </span>
                  </div>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      onClick={() => setProposals([])}
                      className="px-3 py-1.5 rounded-lg bg-white border border-slate-200 text-xs font-semibold"
                    >
                      Discard All
                    </button>
                    <button
                      type="button"
                      disabled={confirming}
                      onClick={handleConfirmProposals}
                      className="inline-flex items-center gap-1 px-3.5 py-1.5 rounded-lg bg-emerald-700 hover:bg-emerald-800 disabled:opacity-50 text-white text-xs font-semibold"
                    >
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      {confirming ? 'Saving...' : 'Confirm & Add to Tasks'}
                    </button>
                  </div>
                </div>

                {proposals.map((p, idx) => (
                  <div
                    key={p._id}
                    className="bg-white rounded-xl p-3 border border-emerald-100 grid grid-cols-1 md:grid-cols-12 gap-2 items-center"
                  >
                    <div className="md:col-span-5 flex items-center gap-2">
                      <input
                        type="checkbox"
                        checked={p.selected}
                        onChange={(e) => {
                          const c = [...proposals];
                          c[idx].selected = e.target.checked;
                          setProposals(c);
                        }}
                      />
                      <input
                        aria-label={`Proposal title ${idx + 1}`}
                        value={p.title}
                        onChange={(e) => {
                          const c = [...proposals];
                          c[idx].title = e.target.value;
                          setProposals(c);
                        }}
                        className="w-full px-2.5 py-1.5 text-xs rounded-lg border border-slate-200 font-medium"
                      />
                    </div>
                    <input
                      aria-label={`Proposal course ${idx + 1}`}
                      value={p.courseCode}
                      placeholder="Course"
                      onChange={(e) => {
                        const c = [...proposals];
                        c[idx].courseCode = e.target.value;
                        setProposals(c);
                      }}
                      className="md:col-span-2 px-2 py-1.5 text-xs rounded-lg border border-slate-200"
                    />
                    <select
                      aria-label={`Proposal priority ${idx + 1}`}
                      value={p.priority}
                      onChange={(e) => {
                        const c = [...proposals];
                        c[idx].priority = e.target.value;
                        setProposals(c);
                      }}
                      className="md:col-span-2 px-2 py-1.5 text-xs rounded-lg border border-slate-200"
                    >
                      <option value="URGENT">URGENT</option>
                      <option value="HIGH">HIGH</option>
                      <option value="MEDIUM">MEDIUM</option>
                      <option value="LOW">LOW</option>
                    </select>
                    <input
                      aria-label={`Proposal due date ${idx + 1}`}
                      type="date"
                      value={p.dueDate}
                      onChange={(e) => {
                        const c = [...proposals];
                        c[idx].dueDate = e.target.value;
                        setProposals(c);
                      }}
                      className="md:col-span-2 px-2 py-1.5 text-xs rounded-lg border border-slate-200"
                    />
                    <button
                      type="button"
                      onClick={() => setProposals((prev) => prev.filter((_, i) => i !== idx))}
                      className="md:col-span-1 text-slate-400 hover:text-rose-600 justify-self-center"
                      aria-label="Remove proposal"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  </div>
                ))}
              </div>
            )}
          </div>

          {/* Filter Bar + Manual Task Form */}
          <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100">
              <div className="text-xs font-bold text-slate-800 uppercase tracking-wider">
                Filter My Tasks ({tasks.length})
              </div>
              <div className="flex flex-wrap items-center gap-2">
                <select
                  aria-label="Task Status Filter"
                  value={statusFilter}
                  onChange={(e) => setStatusFilter(e.target.value)}
                  className="px-3 py-1.5 text-xs rounded-xl border border-slate-200 bg-slate-50 font-semibold"
                >
                  <option value="ALL">Status: All</option>
                  <option value="TO_DO">TO_DO</option>
                  <option value="IN_PROGRESS">IN_PROGRESS</option>
                  <option value="DONE">DONE</option>
                </select>
                <select
                  aria-label="Task Priority Filter"
                  value={priorityFilter}
                  onChange={(e) => setPriorityFilter(e.target.value)}
                  className="px-3 py-1.5 text-xs rounded-xl border border-slate-200 bg-slate-50 font-semibold"
                >
                  <option value="ALL">Priority: All</option>
                  <option value="URGENT">URGENT</option>
                  <option value="HIGH">HIGH</option>
                  <option value="MEDIUM">MEDIUM</option>
                  <option value="LOW">LOW</option>
                </select>
                <label className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-slate-200 bg-slate-50 text-xs font-semibold cursor-pointer">
                  <input
                    type="checkbox"
                    checked={overdueOnly}
                    onChange={(e) => setOverdueOnly(e.target.checked)}
                  />
                  Overdue Only
                </label>
              </div>
            </div>

            <form onSubmit={handleCreateTask} className="grid grid-cols-1 md:grid-cols-6 gap-2.5">
              <input
                required
                placeholder="+ New manual task title..."
                value={taskForm.title}
                onChange={(e) => setTaskForm({ ...taskForm, title: e.target.value })}
                className="md:col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <input
                value={taskForm.courseCode}
                onChange={(e) => setTaskForm({ ...taskForm, courseCode: e.target.value })}
                placeholder="SE 331"
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <select
                value={taskForm.priority}
                onChange={(e) => setTaskForm({ ...taskForm, priority: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              >
                <option value="URGENT">URGENT</option>
                <option value="HIGH">HIGH</option>
                <option value="MEDIUM">MEDIUM</option>
                <option value="LOW">LOW</option>
              </select>
              <input
                type="date"
                value={taskForm.dueDate}
                onChange={(e) => setTaskForm({ ...taskForm, dueDate: e.target.value })}
                className="px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <button type="submit" className="inline-flex items-center justify-center gap-1 px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">
                <Plus className="w-3.5 h-3.5 text-emerald-300" />
                Add Task
              </button>
            </form>
          </div>

          {loadingTasks ? (
            <LoadingState message="Loading faculty tasks..." />
          ) : (
            <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
              {COLUMNS.map((col, colIdx) => {
                const colTasks = tasks.filter((t) => t.status === col.id);
                return (
                  <div key={col.id} className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm space-y-3">
                    <div className="flex items-center justify-between pb-2 border-b border-slate-100">
                      <span className={`text-xs font-bold px-2.5 py-0.5 rounded-full border ${col.badge}`}>
                        {col.label} ({col.id})
                      </span>
                      <span className="text-xs font-semibold text-slate-400">{colTasks.length}</span>
                    </div>
                    <div className="space-y-2.5">
                      {colTasks.map((t) => {
                        const overdue = isTaskOverdue(t);
                        return (
                          <div
                            key={t.id}
                            className={`p-3.5 rounded-xl border space-y-2 ${
                              overdue ? 'bg-rose-50/60 border-rose-200' : 'bg-slate-50 border-slate-200/80'
                            }`}
                          >
                            <div className="flex items-start justify-between gap-2">
                              <span className="text-xs font-bold text-slate-900">#{t.id} {t.title}</span>
                              <button onClick={() => deleteTask(t.id)} className="text-slate-400 hover:text-rose-600" aria-label={`Delete task ${t.id}`}>
                                <Trash2 className="w-3.5 h-3.5" />
                              </button>
                            </div>
                            <div className="flex flex-wrap items-center gap-1.5">
                              <span className="text-[10px] font-bold px-2 py-0.5 rounded bg-white border border-slate-200">{t.priority}</span>
                              {t.courseCode && <span className="text-[10px] font-semibold px-2 py-0.5 rounded bg-emerald-50 text-emerald-800">{t.courseCode}</span>}
                              <span className="text-[10px] px-1.5 py-0.5 rounded bg-slate-200/70 text-slate-600">{t.source}</span>
                              {overdue && (
                                <span className="text-[10px] font-bold px-2 py-0.5 rounded bg-rose-600 text-white">
                                  OVERDUE
                                </span>
                              )}
                              {t.dueDate && <span className="text-[10px] text-slate-500">Due {t.dueDate}</span>}
                              {t.eventStart && (
                                <span className="text-[10px] font-mono text-teal-800">
                                  {t.eventStart.replace('T', ' ').slice(0, 16)}
                                </span>
                              )}
                            </div>
                            <div className="flex items-center justify-between pt-1 border-t border-slate-200/70">
                              {colIdx > 0 ? (
                                <button onClick={() => moveTask(t.id, COLUMNS[colIdx - 1].id)} className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-600 hover:text-emerald-800">
                                  <ArrowLeft className="w-3 h-3" /> {COLUMNS[colIdx - 1].id}
                                </button>
                              ) : <span />}
                              {colIdx < COLUMNS.length - 1 && (
                                <button onClick={() => moveTask(t.id, COLUMNS[colIdx + 1].id)} className="inline-flex items-center gap-1 text-[11px] font-semibold text-emerald-700 hover:text-emerald-900">
                                  {COLUMNS[colIdx + 1].id} <ArrowRight className="w-3 h-3" />
                                </button>
                              )}
                            </div>
                          </div>
                        );
                      })}
                      {colTasks.length === 0 && (
                        <p className="text-xs text-slate-400 text-center py-4">No tasks in {col.label}.</p>
                      )}
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      ) : (
        <div className="space-y-5">
          {/* Task Deadlines & Scheduled Calendar Events Feed */}
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="text-sm font-bold text-slate-900">
                  Upcoming Deadlines &amp; Scheduled Events
                </h3>
                <p className="text-xs text-slate-500">
                  Google Calendar sync: {scheduleFeed.calendarIntegrationEnabled ? 'Enabled' : 'Local Acadex Mode (External Calendar Unconfigured)'}
                </p>
              </div>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-3">
              {(scheduleFeed.tasks || []).map((t) => (
                <div
                  key={t.id}
                  className={`p-3.5 rounded-xl border text-xs space-y-1 ${
                    isTaskOverdue(t) ? 'bg-rose-50/70 border-rose-200' : 'bg-slate-50 border-slate-200'
                  }`}
                >
                  <div className="flex items-center justify-between font-bold text-slate-900">
                    <span className="truncate">{t.title}</span>
                    <span className="text-[10px] px-1.5 py-0.5 rounded bg-white border border-slate-200">{t.status}</span>
                  </div>
                  <div className="text-slate-600">
                    {t.dueDate ? `Due: ${t.dueDate}` : 'No due date'} {t.courseCode ? `• ${t.courseCode}` : ''}
                  </div>
                  {t.eventStart && (
                    <div className="font-mono text-teal-800">
                      Window: {t.eventStart.replace('T', ' ').slice(0, 16)}
                      {t.eventEnd ? ` - ${t.eventEnd.slice(11, 16)}` : ''}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
            <form onSubmit={handleAddSlot} className="lg:col-span-2 bg-white border border-slate-200 rounded-2xl p-5 shadow-sm grid grid-cols-2 md:grid-cols-4 gap-3">
              <div className="col-span-2 md:col-span-4 text-sm font-bold text-slate-900">Add Weekly Routine Slot (Conflict-Checked)</div>
              <select value={slotForm.dayOfWeek} onChange={(e) => setSlotForm({ ...slotForm, dayOfWeek: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200">
                {DAYS.map((d) => <option key={d} value={d}>{d}</option>)}
              </select>
              <input value={slotForm.startTime} onChange={(e) => setSlotForm({ ...slotForm, startTime: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input value={slotForm.endTime} onChange={(e) => setSlotForm({ ...slotForm, endTime: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <select value={slotForm.slotType} onChange={(e) => setSlotForm({ ...slotForm, slotType: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200">
                <option value="LECTURE">LECTURE</option>
                <option value="LAB">LAB</option>
                <option value="OFFICE_HOURS">OFFICE HOURS</option>
                <option value="MEETING">MEETING</option>
              </select>
              <input required value={slotForm.title} onChange={(e) => setSlotForm({ ...slotForm, title: e.target.value })} placeholder="Title" className="col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input required value={slotForm.room} onChange={(e) => setSlotForm({ ...slotForm, room: e.target.value })} placeholder="Room" className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <button type="submit" className="px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">Book Slot</button>
            </form>

            <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm">
              <div className="flex items-center justify-between mb-3">
                <span className="text-xs font-bold text-slate-900 flex items-center gap-1.5">
                  <Clock className="w-4 h-4 text-emerald-700" /> Free Slots
                </span>
                <select value={freeDay} onChange={(e) => setFreeDay(e.target.value)} className="px-2 py-1 text-xs rounded-lg border border-slate-200">
                  {DAYS.map((d) => <option key={d} value={d}>{d}</option>)}
                </select>
              </div>
              <div className="flex flex-wrap gap-2">
                {freeSlots.map((w) => (
                  <span key={w} className="px-2.5 py-1 rounded-lg bg-emerald-50 border border-emerald-200 text-emerald-800 text-xs font-mono font-semibold">{w}</span>
                ))}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-4">
            {DAYS.map((day) => {
              const daySlots = slots.filter((s) => s.dayOfWeek === day);
              return (
                <div key={day} className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm">
                  <div className="flex items-center justify-between mb-2.5 pb-2 border-b border-slate-100">
                    <span className="text-xs font-bold text-slate-700 flex items-center gap-1.5">
                      <Calendar className="w-3.5 h-3.5 text-emerald-700" /> {day}
                    </span>
                    <span className="text-[11px] text-slate-400">{daySlots.length} slot(s)</span>
                  </div>
                  <div className="space-y-2">
                    {daySlots.map((s) => (
                      <div key={s.id} className="p-3 rounded-xl bg-slate-50 border border-slate-100 flex items-start justify-between">
                        <div>
                          <div className="text-xs font-mono font-semibold text-emerald-800">{s.startTime} – {s.endTime} • {s.room}</div>
                          <div className="text-xs font-semibold text-slate-900 mt-0.5">{s.title}</div>
                          <div className="text-[11px] text-slate-500">{s.slotType} {s.courseCode ? `• ${s.courseCode}` : ''}</div>
                        </div>
                        <button onClick={() => handleDeleteSlot(s.id)} className="text-slate-400 hover:text-rose-600"><Trash2 className="w-3.5 h-3.5" /></button>
                      </div>
                    ))}
                    {daySlots.length === 0 && <p className="text-xs text-slate-400">No slots booked.</p>}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      )}
    </div>
  );
}
