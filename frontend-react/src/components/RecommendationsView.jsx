import React, { useEffect, useState } from 'react';
import {
  Award,
  CheckCircle,
  FileText,
  Plus,
  Printer,
  Save,
  ShieldCheck,
  Sparkles,
} from 'lucide-react';
import { api } from '../api/client';
import { EmptyState, LoadingState } from './ui/SharedUI';

const PURPOSES = ['HIGHER_STUDY', 'SCHOLARSHIP', 'INTERNSHIP', 'RESEARCH', 'JOB'];

export default function RecommendationsView({ notify, onMutated }) {
  const [letters, setLetters] = useState([]);
  const [students, setStudents] = useState([]);
  const [statusFilter, setStatusFilter] = useState('ALL');
  const [selected, setSelected] = useState(null);
  const [draftPreview, setDraftPreview] = useState(null);
  const [showCreate, setShowCreate] = useState(false);
  const [generating, setGenerating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [loading, setLoading] = useState(true);
  const [verifyCode, setVerifyCode] = useState('');
  const [verifyResult, setVerifyResult] = useState(null);

  const [form, setForm] = useState({
    studentId: '',
    purpose: 'HIGHER_STUDY',
    targetInstitution: 'University of Waterloo',
    programName: 'M.Sc. in Software Engineering',
    highlightsNotes: '',
  });

  const load = async (targetStatus = statusFilter) => {
    setLoading(true);
    try {
      const [lList, sList] = await Promise.all([
        api.getRecommendations(targetStatus),
        api.getStudents(),
      ]);
      setLetters(lList);
      setStudents(sList);
      if (lList.length > 0) {
        setSelected((prev) => lList.find((x) => x.id === prev?.id) || lList[0]);
      } else {
        setSelected(null);
      }
      if (sList.length > 0 && !form.studentId) {
        setForm((p) => ({ ...p, studentId: String(sList[0].id) }));
      }
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    load(statusFilter);
  }, [statusFilter]);

  const handleGenerateDraft = async (e) => {
    e.preventDefault();
    if (!form.studentId || generating) return;
    setGenerating(true);
    try {
      const draft = await api.draftRecommendation({
        studentId: Number(form.studentId),
        purpose: form.purpose,
        targetInstitution: form.targetInstitution,
        programName: form.programName,
        highlightsNotes: form.highlightsNotes,
      });
      setDraftPreview(draft);
      notify('AI-generated draft ready for review');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setGenerating(false);
    }
  };

  const handleSavePreviewAsDraft = async () => {
    if (!draftPreview || saving) return;
    setSaving(true);
    try {
      const created = await api.createRecommendation({
        studentId: draftPreview.studentId,
        studentRegId: draftPreview.studentRegId,
        sectionId: draftPreview.sectionId,
        purpose: draftPreview.purpose,
        targetInstitution: draftPreview.targetInstitution,
        programName: draftPreview.programName,
        achievements: draftPreview.verifiedAchievements,
        highlightsNotes: draftPreview.highlightsNotes,
        draftText: draftPreview.draftText,
        finalText: draftPreview.draftText,
      });
      setDraftPreview(null);
      setShowCreate(false);
      setStatusFilter('ALL');
      await load('ALL');
      setSelected(created);
      onMutated?.();
      notify(`Saved draft ${created.refNumber} to MySQL`);
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleSaveDraftEdits = async () => {
    if (!selected || saving) return;
    setSaving(true);
    try {
      const updated = await api.patchRecommendation(selected.id, {
        finalText: selected.finalText || selected.letterBody,
        letterBody: selected.finalText || selected.letterBody,
        highlightsNotes: selected.highlightsNotes || '',
        targetInstitution: selected.recipientInstitution,
        purpose: selected.purpose,
      });
      setSelected(updated);
      await load(statusFilter);
      onMutated?.();
      notify('Saved recommendation draft');
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleApprove = async () => {
    if (!selected || saving) return;
    const text = (selected.finalText ?? selected.letterBody ?? '').trim();
    if (!text) {
      notify('Final letter text cannot be empty before approval.', 'error');
      return;
    }
    setSaving(true);
    try {
      const approved = await api.approveRecommendation(selected.id, text);
      setSelected(approved);
      setVerifyCode(approved.verificationCode || approved.refNumber || '');
      await load(statusFilter);
      onMutated?.();
      notify(`Approved! Verification Code: ${approved.verificationCode}`);
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setSaving(false);
    }
  };

  const handleVerify = async (e) => {
    e.preventDefault();
    if (!verifyCode.trim()) return;
    try {
      const res = await api.verifyRecommendation(verifyCode.trim());
      setVerifyResult({ ok: true, data: res });
    } catch (err) {
      setVerifyResult({ ok: false, message: err.message });
    }
  };

  const activeText = selected ? (selected.finalText ?? selected.letterBody ?? '') : '';

  return (
    <div className="space-y-5">
      {/* Header & Public Verifier Checker */}
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-bold text-slate-900">Recommendation Letters &amp; Public Verifier</h2>
          <p className="text-xs text-slate-500">
            Drafted strictly from verified MySQL academic &amp; attendance records • Faculty approval issues unique verification codes
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <form onSubmit={handleVerify} className="flex items-center gap-1.5">
            <input
              aria-label="Verify Verification Code"
              value={verifyCode}
              onChange={(e) => setVerifyCode(e.target.value)}
              placeholder="Verify REC-DIU-2026-041"
              className="px-3 py-1.5 text-xs rounded-xl border border-slate-200 font-mono"
            />
            <button type="submit" className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-emerald-200 bg-emerald-50 text-emerald-800 text-xs font-semibold">
              <ShieldCheck className="w-3.5 h-3.5" /> Verify Code
            </button>
          </form>
          <button
            onClick={() => setShowCreate(!showCreate)}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold"
          >
            <Plus className="w-4 h-4 text-emerald-300" /> Draft New Recommendation
          </button>
        </div>
      </div>

      {verifyResult && (
        <div className={`p-3.5 rounded-xl border text-xs font-medium ${verifyResult.ok ? 'bg-emerald-50 border-emerald-200 text-emerald-900' : 'bg-rose-50 border-rose-200 text-rose-800'}`}>
          {verifyResult.ok
            ? `Authentic DIU Record (${verifyResult.data.valid ? 'VALID' : 'UNAPPROVED'}): ${verifyResult.data.verificationCode} • ${verifyResult.data.studentName} (${verifyResult.data.studentRegId}) → ${verifyResult.data.recipientInstitution} [${verifyResult.data.status}]`
            : `Verification failed: ${verifyResult.message}`}
        </div>
      )}

      {/* AI Draft Generator Form */}
      {showCreate && (
        <div className="bg-white border border-emerald-200 rounded-2xl p-5 shadow-sm space-y-4">
          <form onSubmit={handleGenerateDraft} className="grid grid-cols-1 md:grid-cols-4 gap-3">
            <select
              aria-label="Recommendation Student Select"
              value={form.studentId}
              onChange={(e) => setForm({ ...form, studentId: e.target.value })}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200"
            >
              {students.map((s) => (
                <option key={s.id} value={s.id}>{s.studentId} — {s.fullName}</option>
              ))}
            </select>
            <select
              aria-label="Recommendation Purpose"
              value={form.purpose}
              onChange={(e) => setForm({ ...form, purpose: e.target.value })}
              className="px-3 py-2 text-xs rounded-xl border border-slate-200"
            >
              {PURPOSES.map((p) => (
                <option key={p} value={p}>{p}</option>
              ))}
            </select>
            <input
              required
              value={form.targetInstitution}
              onChange={(e) => setForm({ ...form, targetInstitution: e.target.value })}
              placeholder="Target Institution"
              className="px-3 py-2 text-xs rounded-xl border border-slate-200"
            />
            <input
              required
              value={form.programName}
              onChange={(e) => setForm({ ...form, programName: e.target.value })}
              placeholder="Target Program / Role"
              className="px-3 py-2 text-xs rounded-xl border border-slate-200"
            />
            <input
              value={form.highlightsNotes}
              onChange={(e) => setForm({ ...form, highlightsNotes: e.target.value })}
              placeholder="Key highlights & project strengths..."
              className="md:col-span-3 px-3 py-2 text-xs rounded-xl border border-slate-200"
            />
            <button
              type="submit"
              disabled={generating}
              className="inline-flex items-center justify-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold disabled:opacity-50"
            >
              <Sparkles className="w-3.5 h-3.5 text-emerald-300" />
              {generating ? 'Processing with AI...' : 'Generate AI Draft'}
            </button>
          </form>

          {generating && (
            <div className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-xs font-semibold text-emerald-900">
              Processing with AI...
            </div>
          )}

          {draftPreview && (
            <div className="p-4 rounded-xl bg-emerald-50/70 border border-emerald-200 space-y-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="px-2.5 py-0.5 rounded-full bg-amber-100 border border-amber-300 text-amber-900 text-[10px] font-bold uppercase">
                    {draftPreview.label || 'AI-generated draft'}
                  </span>
                  <span className="text-xs font-bold text-slate-900">
                    {draftPreview.studentName} ({draftPreview.studentRegId}) → {draftPreview.targetInstitution}
                  </span>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    onClick={() => setDraftPreview(null)}
                    className="px-3 py-1.5 rounded-lg border border-slate-200 bg-white text-xs font-semibold"
                  >
                    Discard
                  </button>
                  <button
                    type="button"
                    disabled={saving}
                    onClick={handleSavePreviewAsDraft}
                    className="inline-flex items-center gap-1 px-4 py-1.5 rounded-lg bg-emerald-700 text-white text-xs font-semibold"
                  >
                    <Save className="w-3.5 h-3.5" />
                    Save Draft to MySQL
                  </button>
                </div>
              </div>

              {draftPreview.notice && (
                <div className="p-2.5 rounded-lg bg-amber-50 border border-amber-200 text-xs text-amber-900">
                  {draftPreview.notice}
                </div>
              )}

              <textarea
                rows={10}
                aria-label="Generated Recommendation Draft"
                value={draftPreview.draftText}
                onChange={(e) => setDraftPreview({ ...draftPreview, draftText: e.target.value })}
                className="w-full p-3 text-xs font-serif rounded-xl border border-emerald-200 bg-white"
              />
            </div>
          )}
        </div>
      )}

      {/* Status Filter + Saved Letters Split View */}
      <div className="flex items-center gap-2">
        {['ALL', 'DRAFT', 'APPROVED', 'ARCHIVED'].map((st) => (
          <button
            key={st}
            onClick={() => setStatusFilter(st)}
            className={`px-3 py-1.5 rounded-xl text-xs font-semibold border ${
              statusFilter === st
                ? 'bg-[#0b2926] text-white border-[#0b2926]'
                : 'bg-white text-slate-600 border-slate-200 hover:bg-slate-50'
            }`}
          >
            {st}
          </button>
        ))}
      </div>

      {loading ? (
        <LoadingState message="Loading recommendation letters..." />
      ) : (
        <div className="grid grid-cols-1 lg:grid-cols-3 gap-5">
          <div className="bg-white border border-slate-200 rounded-2xl shadow-sm divide-y divide-slate-100">
            {letters.map((l) => (
              <button
                key={l.id}
                onClick={() => setSelected(l)}
                className={`w-full text-left p-4 transition ${selected?.id === l.id ? 'bg-emerald-50/70' : 'hover:bg-slate-50'}`}
              >
                <div className="flex items-center justify-between gap-2 mb-1">
                  <span className="font-mono text-[11px] font-bold text-emerald-800 bg-emerald-50 px-2 py-0.5 rounded">
                    {l.verificationCode || l.refNumber}
                  </span>
                  <span className={`text-[10px] font-bold px-2 py-0.5 rounded ${
                    l.status === 'APPROVED' ? 'bg-emerald-100 text-emerald-800' : 'bg-slate-100 text-slate-700'
                  }`}>
                    {l.status}
                  </span>
                </div>
                <div className="text-sm font-semibold text-slate-900">{l.studentName}</div>
                <div className="text-xs text-slate-500">{l.purpose} · {l.recipientInstitution}</div>
              </button>
            ))}
            {letters.length === 0 && (
              <div className="p-6">
                <EmptyState title="No letters found" message="No recommendation letters match this status filter." />
              </div>
            )}
          </div>

          <div className="lg:col-span-2 bg-white border border-slate-200 rounded-2xl p-5 shadow-sm">
            {selected ? (
              <div className="space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-3">
                  <div>
                    <div className="inline-flex flex-wrap items-center gap-2">
                      <span className="text-xs font-mono font-bold px-2 py-0.5 rounded bg-emerald-50 text-emerald-800">
                        {selected.verificationCode ? `Verification Code: ${selected.verificationCode}` : `Draft Ref: ${selected.refNumber}`}
                      </span>
                      <span className="text-xs font-semibold text-slate-500">{selected.status}</span>
                    </div>
                    <h3 className="text-base font-bold text-slate-900 mt-1">
                      {selected.studentName} ({selected.studentRegId}) → {selected.recipientInstitution}
                    </h3>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    <button
                      onClick={handleSaveDraftEdits}
                      disabled={saving}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 text-xs font-semibold hover:bg-slate-50"
                    >
                      <Save className="w-3.5 h-3.5" /> Save Draft
                    </button>
                    <button
                      onClick={handleApprove}
                      disabled={saving}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold"
                    >
                      <CheckCircle className="w-3.5 h-3.5" /> Approve &amp; Generate Verification Code
                    </button>
                    <button
                      onClick={() => api.exportRecommendationPdf(selected.id)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#0b2926] text-white text-xs font-semibold"
                    >
                      <FileText className="w-3.5 h-3.5 text-emerald-300" /> Export PDF
                    </button>
                    <button
                      onClick={() => api.exportRecommendationTxt(selected.id)}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 text-xs font-semibold"
                    >
                      TXT
                    </button>
                    <button
                      type="button"
                      onClick={() => window.print()}
                      className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl border border-slate-200 text-xs font-semibold"
                    >
                      <Printer className="w-3.5 h-3.5" /> Print
                    </button>
                  </div>
                </div>

                {selected.achievements && (
                  <div className="p-3 rounded-xl bg-slate-50 border border-slate-200 text-xs text-slate-700 whitespace-pre-line">
                    <span className="font-bold text-slate-900">Verified DB Summary: </span>
                    {selected.achievements}
                  </div>
                )}

                <textarea
                  rows={14}
                  aria-label="Recommendation Letter Editor"
                  value={activeText}
                  onChange={(e) =>
                    setSelected({ ...selected, finalText: e.target.value, letterBody: e.target.value })
                  }
                  className="w-full p-4 text-sm leading-relaxed rounded-xl border border-slate-200 font-serif text-slate-800"
                />
              </div>
            ) : (
              <div className="p-8 text-center text-xs text-slate-400 flex flex-col items-center gap-2">
                <Award className="w-6 h-6 text-slate-300" /> Select a recommendation letter to review.
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
