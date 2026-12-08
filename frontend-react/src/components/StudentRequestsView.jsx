import React, { useEffect, useState } from 'react';
import { ArrowLeft, FileText, Paperclip, Plus, RefreshCw } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { api } from '../api/client';
import { EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

const TYPES = ['MAKEUP_QUIZ', 'MISSED_MIDTERM', 'ASSIGNMENT_EXTENSION', 'PRESENTATION_RESCHEDULING', 'COUNSELLING'];

export default function StudentRequestsView({ notify }) {
  const navigate = useNavigate();
  const [tickets, setTickets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [file, setFile] = useState(null);
  const [saving, setSaving] = useState(false);
  const [form, setForm] = useState({ category: 'MAKEUP_QUIZ', courseCode: 'SE 331', subject: '', reason: '' });
  const load = async () => {
    setLoading(true);
    try { setTickets(await api.getTickets()); setError(''); }
    catch (e) { setError(e.message); }
    finally { setLoading(false); }
  };
  useEffect(() => { load(); }, []);

  const selectFile = (candidate) => {
    if (!candidate) { setFile(null); return; }
    const ext = candidate.name.split('.').pop().toLowerCase();
    if (!['pdf', 'png', 'jpg', 'jpeg', 'docx'].includes(ext)) { setError('Choose a PDF, PNG, JPG, JPEG, or DOCX file.'); return; }
    if (candidate.size > 5 * 1024 * 1024) { setError('Attachments must be 5 MB or smaller.'); return; }
    setError(''); setFile(candidate);
  };
  const submit = async (e) => {
    e.preventDefault();
    if (!form.reason.trim()) { setError('Please explain the reason for your request.'); return; }
    setSaving(true);
    try {
      await api.createTicketWithAttachment({ ...form, description: form.reason }, file);
      setForm({ category: 'MAKEUP_QUIZ', courseCode: 'SE 331', subject: '', reason: '' }); setFile(null);
      await load(); notify?.('Academic request submitted.');
    } catch (err) { setError(err.message); }
    finally { setSaving(false); }
  };
  const openAttachment = async (id) => {
    try { const url = await api.getTicketAttachment(id); window.open(url, '_blank', 'noopener,noreferrer'); }
    catch (e) { notify?.(e.message, 'error'); }
  };
  if (loading) return <LoadingState message="Loading your requests..." />;
  return <div className="space-y-5">
    <button onClick={() => navigate('/student')} className="inline-flex items-center gap-2 text-xs font-semibold text-emerald-800"><ArrowLeft className="w-4 h-4" /> Student Portal</button>
    <ErrorBanner message={error} onDismiss={() => setError('')} />
    <form onSubmit={submit} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
      <div><h2 className="text-lg font-bold text-slate-900 flex items-center gap-2"><Plus className="w-5 h-5 text-emerald-700" /> New Academic Request</h2><p className="text-xs text-slate-500 mt-1">Your request will be routed to the course faculty or your academic mentor.</p></div>
      <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
        <select value={form.category} onChange={e => setForm({ ...form, category: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200">{TYPES.map(t => <option key={t}>{t}</option>)}</select>
        <input value={form.courseCode} onChange={e => setForm({ ...form, courseCode: e.target.value })} placeholder="Course code (optional)" className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
        <input required value={form.subject} onChange={e => setForm({ ...form, subject: e.target.value })} placeholder="Request subject" className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
      </div>
      <textarea required rows={4} value={form.reason} onChange={e => setForm({ ...form, reason: e.target.value })} placeholder="Explain the reason for your request" className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200" />
      <div className="flex flex-wrap items-center justify-between gap-3"><label className="inline-flex items-center gap-2 text-xs text-slate-600 cursor-pointer"><Paperclip className="w-4 h-4" />{file?.name || 'Attach PDF, PNG, JPG, JPEG, or DOCX (max 5 MB)'}<input type="file" accept=".pdf,.png,.jpg,.jpeg,.docx" className="sr-only" onChange={e => selectFile(e.target.files?.[0])} /></label><button disabled={saving} className="px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold disabled:opacity-50">{saving ? 'Submitting...' : 'Submit Request'}</button></div>
    </form>
    <section className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
      <div className="flex justify-between items-center"><div><h2 className="text-base font-bold">My Requests</h2><p className="text-xs text-slate-500">Status history and staff feedback</p></div><button onClick={load} className="p-2 rounded-lg hover:bg-slate-100" aria-label="Refresh requests"><RefreshCw className="w-4 h-4" /></button></div>
      {tickets.length === 0 ? <EmptyState title="No requests yet" subtitle="Submit a request above and follow its progress here." /> : <div className="space-y-3">{tickets.map(t => {
        let history = []; try { history = JSON.parse(t.statusHistoryJson || '[]'); } catch { history = []; }
        return <article key={t.id} className="p-4 rounded-xl border border-slate-200 bg-slate-50/60 space-y-3">
          <div className="flex flex-wrap items-start justify-between gap-2"><div><span className="font-mono text-xs font-bold text-emerald-800">{t.ticketCode}</span><h3 className="font-semibold text-sm">{t.subject}</h3><p className="text-xs text-slate-500">{t.category} · {t.courseCode || 'General request'}</p></div><span className="px-2.5 py-1 rounded-full bg-white border border-slate-200 text-xs font-bold">{t.status}</span></div>
          <p className="text-xs text-slate-700">{t.reason || t.description}</p>
          {t.attachmentPath && <button onClick={() => openAttachment(t.id)} className="inline-flex gap-1.5 items-center text-xs text-emerald-800 font-semibold"><FileText className="w-4 h-4" /> View attachment</button>}
          {t.facultyRemark && <div className="text-xs rounded-lg bg-amber-50 border border-amber-200 p-3"><b>Faculty / mentor remark</b><p className="mt-1">{t.facultyRemark}</p></div>}
          <ol className="flex flex-wrap gap-2">{history.map((h, i) => <li key={`${h.timestamp}-${i}`} className="px-2.5 py-1.5 rounded-lg bg-white border border-slate-200 text-[10px]"><b>{h.toStatus}</b><span className="block text-slate-500">{h.timestamp ? new Date(h.timestamp).toLocaleString() : ''}{h.remark ? ` · ${h.remark}` : ''}</span></li>)}</ol>
        </article>;
      })}</div>}
    </section>
  </div>;
}
