import React, { useEffect, useRef, useState } from 'react';
import {
  Bot,
  BookMarked,
  CheckCircle2,
  FileSpreadsheet,
  FileText,
  Plus,
  Send,
  ShieldAlert,
  Sparkles,
  Trash2,
  Upload,
  XCircle,
} from 'lucide-react';
import { api } from '../api/client';

const QUICK_PROMPTS = [
  'Brief me on pending tickets and tasks',
  'Draft warning notice for 241-35-103 in SE 332',
  'What is the 72 hours makeup exam policy?',
  'What is the campus parking fee policy?',
  'Create a 15-mark quiz template for SE 332',
];

export default function AiTemplatesView({ selectedCourseCode, notify, onMutated }) {
  const [subTab, setSubTab] = useState('chat');
  const [sessions, setSessions] = useState([]);
  const [activeSessionId, setActiveSessionId] = useState('default-workspace');
  const [messages, setMessages] = useState([]);
  const [input, setInput] = useState('');
  const [sending, setSending] = useState(false);
  const [handledHitl, setHandledHitl] = useState({});

  // Templates
  const [templates, setTemplates] = useState([]);
  const [showAddTpl, setShowAddTpl] = useState(false);
  const [tplForm, setTplForm] = useState({
    title: '',
    courseCode: selectedCourseCode || 'SE 331',
    assessmentType: 'RUBRIC',
    totalMarks: 15,
    durationMinutes: 30,
    obeMapping: 'CO3 -> PO3, Bloom C4',
    q1: 'System design & security verification criterion',
    q2: 'Implementation & automated test coverage criterion',
  });

  // Policy RAG
  const [policies, setPolicies] = useState([]);
  const [ragQ, setRagQ] = useState('');
  const [ragRes, setRagRes] = useState(null);
  const policyFileRef = useRef(null);
  const bottomRef = useRef(null);

  // FR-07 AI Faculty Assistant & Rubric Workbook Generator
  const [sections, setSections] = useState([]);
  const [assistantSectionId, setAssistantSectionId] = useState('');
  const [assistantQuestion, setAssistantQuestion] = useState('');
  const [assistantBusy, setAssistantBusy] = useState(false);
  const [assistantResult, setAssistantResult] = useState(null);

  const [rubrics, setRubrics] = useState([]);
  const [rubricForm, setRubricForm] = useState({
    sectionId: '',
    topic: 'Capstone Architecture & Security Defense',
    assessmentType: 'PRESENTATION',
    maxMarks: 8,
    notes: 'CO3 -> PO3, Bloom C5',
  });
  const [rubricDraft, setRubricDraft] = useState(null);
  const [rubricBusy, setRubricBusy] = useState(false);

  const loadChat = async (sid = activeSessionId) => {
    try {
      const [sess, msgs] = await Promise.all([api.getChatSessions(), api.getSessionMessages(sid)]);
      setSessions(sess);
      setMessages(msgs);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const loadTemplatesAndPolicies = async () => {
    try {
      const [tpls, pols, secs, rList] = await Promise.all([
        api.getTemplates(),
        api.getPolicies(),
        api.getAnalyticsSections(),
        api.getRubrics(),
      ]);
      setTemplates(tpls);
      setPolicies(pols);
      setSections(secs || []);
      setRubrics(rList || []);
      if (secs?.length > 0) {
        const matched = secs.find((s) => s.courseCode === selectedCourseCode) || secs[0];
        setAssistantSectionId((prev) => prev || String(matched.sectionId));
        setRubricForm((prev) => ({ ...prev, sectionId: prev.sectionId || String(matched.sectionId) }));
      }
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleRunAssistant = async (e) => {
    e?.preventDefault?.();
    if (!assistantSectionId || assistantBusy) return;
    setAssistantBusy(true);
    try {
      const res = await api.runFacultyAssistant({
        sectionId: Number(assistantSectionId),
        question: assistantQuestion,
      });
      setAssistantResult(res);
      onMutated?.();
      notify('Advisory AI insights generated');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setAssistantBusy(false);
    }
  };

  const handleGenerateRubricDraft = async (e) => {
    e?.preventDefault?.();
    if (rubricBusy) return;
    setRubricBusy(true);
    try {
      const draft = await api.generateRubricDraft({
        topic: rubricForm.topic,
        assessmentType: rubricForm.assessmentType,
        maxMarks: Number(rubricForm.maxMarks),
        notes: rubricForm.notes,
      });
      setRubricDraft(draft);
      notify('Generated editable AI rubric draft');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setRubricBusy(false);
    }
  };

  const handleSaveRubricTemplate = async () => {
    if (!rubricDraft || rubricBusy) return;
    setRubricBusy(true);
    try {
      const saved = await api.saveRubric({
        sectionId: rubricForm.sectionId ? Number(rubricForm.sectionId) : null,
        title: rubricDraft.title,
        assessmentType: rubricDraft.assessmentType,
        maxMarks: Number(rubricDraft.maxMarks),
        source: rubricDraft.source || 'AI_DRAFT',
        criteria: rubricDraft.criteria.map((c) => ({
          criterion: c.criterion,
          description: c.description,
          coTag: c.coTag,
          maxMarks: Number(c.maxMarks),
        })),
      });
      setRubricDraft(null);
      setRubrics(await api.getRubrics());
      onMutated?.();
      notify(`Saved rubric "${saved.title}"`);
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      setRubricBusy(false);
    }
  };

  useEffect(() => {
    loadChat(activeSessionId);
  }, [activeSessionId]);

  useEffect(() => {
    loadTemplatesAndPolicies();
  }, []);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages]);

  const handleNewSession = async () => {
    try {
      const created = await api.createChatSession(
        `${selectedCourseCode} Operations`,
        selectedCourseCode
      );
      setActiveSessionId(created.sessionKey);
      await loadChat(created.sessionKey);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleSend = async (textOverride) => {
    const msg = (textOverride ?? input).trim();
    if (!msg || sending) return;
    setSending(true);
    if (!textOverride) setInput('');
    try {
      const res = await api.sendChatMessage({
        sessionId: activeSessionId,
        courseCode: selectedCourseCode,
        message: msg,
      });
      setMessages((prev) => [...prev, res.userMessage, res.agentMessage]);
      onMutated?.();
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setSending(false);
    }
  };

  const handleHitl = async (msgId, payload, approved) => {
    if (sending) return;
    setSending(true);
    try {
      const res = await api.confirmChatAction({ ...payload, approved }, activeSessionId);
      setHandledHitl((p) => ({ ...p, [msgId]: approved ? 'APPROVED' : 'CANCELLED' }));
      setMessages((prev) => [...prev, res.agentMessage]);
      onMutated?.();
      notify(approved ? 'Confirmed & saved to MySQL' : 'Cancelled');
    } catch (e) {
      notify(e.message, 'error');
    } finally {
      setSending(false);
    }
  };

  const handleCreateTemplate = async (e) => {
    e.preventDefault();
    const half = Math.floor(Number(tplForm.totalMarks) / 2);
    try {
      await api.createTemplate({
        title: tplForm.title,
        courseCode: tplForm.courseCode,
        assessmentType: tplForm.assessmentType,
        totalMarks: Number(tplForm.totalMarks),
        durationMinutes: Number(tplForm.durationMinutes),
        obeMapping: tplForm.obeMapping,
        instructions: 'Evaluate strictly against course OBE rubric.',
        questionsJson: JSON.stringify([
          { qNo: 1, marks: half, co: 'CO2', question: tplForm.q1 },
          { qNo: 2, marks: Number(tplForm.totalMarks) - half, co: 'CO3', question: tplForm.q2 },
        ]),
      });
      setShowAddTpl(false);
      await loadTemplatesAndPolicies();
      notify('Assessment template created');
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handlePolicyRag = async (e) => {
    e.preventDefault();
    if (!ragQ.trim()) return;
    try {
      setRagRes(await api.askPolicyRag(ragQ));
    } catch (err) {
      notify(err.message, 'error');
    }
  };

  const handlePolicyUpload = async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      await api.uploadPolicyFile(file, 'GENERAL', 'Fall 2026');
      await loadTemplatesAndPolicies();
      notify('Policy document uploaded & indexed');
    } catch (err) {
      notify(err.message, 'error');
    } finally {
      e.target.value = '';
    }
  };

  const parseMeta = (m) => {
    try {
      return m?.metadataJson ? JSON.parse(m.metadataJson) : {};
    } catch {
      return {};
    }
  };

  return (
    <div className="space-y-5">
      <div className="inline-flex flex-wrap bg-white border border-slate-200 rounded-xl p-1 shadow-sm gap-1">
        {[
          ['assistant', 'AI Faculty Assistant'],
          ['rubrics', 'Rubric & Excel Generator'],
          ['chat', 'AI Operations Chat'],
          ['templates', 'Assessment Templates (.xlsx / .pdf)'],
          ['policies', 'Policy RAG & Docs'],
        ].map(([id, label]) => (
          <button
            key={id}
            onClick={() => setSubTab(id)}
            className={`px-4 py-2 rounded-lg text-xs font-semibold transition ${
              subTab === id ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      {subTab === 'assistant' && (
        <div className="space-y-5">
          <form onSubmit={handleRunAssistant} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
                  <Bot className="w-5 h-5 text-emerald-700" />
                  AI Faculty Assistant (Read-Only Advisory Insights)
                </h2>
                <p className="text-xs text-slate-500">
                  Reads deterministic section analytics and early-warning metrics to draft advising observations — never computes grades or mutates student records.
                </p>
              </div>
              <span className="px-2.5 py-1 rounded-full bg-amber-50 border border-amber-200 text-amber-900 text-[11px] font-bold">
                Advisory Only
              </span>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-3 gap-3">
              <div>
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Owned Section</label>
                <select
                  aria-label="Assistant Section Select"
                  value={assistantSectionId}
                  onChange={(e) => setAssistantSectionId(e.target.value)}
                  className="w-full px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
                >
                  {sections.map((s) => (
                    <option key={s.sectionId} value={s.sectionId}>
                      {s.courseCode} — Sec {s.sectionName} ({s.semester})
                    </option>
                  ))}
                </select>
              </div>
              <div className="md:col-span-2">
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Focus Question (optional)</label>
                <div className="flex gap-2">
                  <input
                    value={assistantQuestion}
                    onChange={(e) => setAssistantQuestion(e.target.value)}
                    placeholder="e.g. Which students need pre-final attendance or midterm recovery follow-ups?"
                    className="flex-1 px-3 py-2 text-xs rounded-xl border border-slate-200"
                  />
                  <button
                    type="submit"
                    disabled={assistantBusy || !assistantSectionId}
                    className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold"
                  >
                    <Sparkles className="w-3.5 h-3.5 text-emerald-300" />
                    {assistantBusy ? 'Processing with AI...' : 'Generate Advisory Insights'}
                  </button>
                </div>
              </div>
            </div>

            {assistantBusy && (
              <div className="p-3 rounded-xl bg-emerald-50 border border-emerald-200 text-xs font-semibold text-emerald-900">
                Processing with AI...
              </div>
            )}
          </form>

          {assistantResult && (
            <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
              <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100">
                <div className="flex items-center gap-2">
                  <span className="px-2.5 py-0.5 rounded-full bg-amber-100 border border-amber-300 text-amber-900 text-[11px] font-bold uppercase">
                    {assistantResult.label || 'AI-generated draft'}
                  </span>
                  <span className="text-sm font-bold text-slate-900">
                    {assistantResult.courseCode} · Sec {assistantResult.sectionName}
                  </span>
                </div>
                <span className="text-[11px] text-slate-500">{assistantResult.disclaimer}</span>
              </div>

              {assistantResult.notice && (
                <div className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
                  {assistantResult.notice}
                </div>
              )}

              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <div className="p-4 rounded-xl bg-slate-50 border border-slate-200 space-y-2">
                  <div className="text-xs font-bold uppercase text-slate-700">Advisory Observations</div>
                  <ul className="space-y-1.5 text-xs text-slate-700 list-disc pl-4">
                    {(assistantResult.insights || []).map((line, i) => (
                      <li key={i}>{line}</li>
                    ))}
                  </ul>
                </div>
                <div className="p-4 rounded-xl bg-emerald-50/70 border border-emerald-200 space-y-2">
                  <div className="text-xs font-bold uppercase text-emerald-900">Suggested Follow-Up Actions</div>
                  <ul className="space-y-1.5 text-xs text-emerald-950 list-disc pl-4">
                    {(assistantResult.suggestedActions || []).map((act, i) => (
                      <li key={i}>{act}</li>
                    ))}
                  </ul>
                </div>
              </div>
            </div>
          )}
        </div>
      )}

      {subTab === 'rubrics' && (
        <div className="space-y-5">
          <form onSubmit={handleGenerateRubricDraft} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
            <div>
              <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
                <FileSpreadsheet className="w-5 h-5 text-emerald-700" />
                Rubric &amp; Excel Workbook Generator
              </h2>
              <p className="text-xs text-slate-500">
                Draft balanced rubric criteria, review &amp; adjust weights to match Max Marks, save to MySQL, and export an `.xlsx` evaluation sheet with live Excel SUM formulas.
              </p>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-5 gap-3">
              <div className="md:col-span-2">
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Topic / Title</label>
                <input
                  required
                  value={rubricForm.topic}
                  onChange={(e) => setRubricForm({ ...rubricForm, topic: e.target.value })}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200"
                />
              </div>
              <div>
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Section</label>
                <select
                  aria-label="Rubric Section Select"
                  value={rubricForm.sectionId}
                  onChange={(e) => setRubricForm({ ...rubricForm, sectionId: e.target.value })}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 bg-slate-50"
                >
                  <option value="">General Template</option>
                  {sections.map((s) => (
                    <option key={s.sectionId} value={s.sectionId}>
                      {s.courseCode} — Sec {s.sectionName}
                    </option>
                  ))}
                </select>
              </div>
              <div>
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Assessment Type</label>
                <select
                  value={rubricForm.assessmentType}
                  onChange={(e) => setRubricForm({ ...rubricForm, assessmentType: e.target.value })}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200 bg-slate-50"
                >
                  <option value="PRESENTATION">PRESENTATION</option>
                  <option value="MIDTERM">MIDTERM</option>
                  <option value="QUIZ">QUIZ</option>
                  <option value="ASSIGNMENT">ASSIGNMENT</option>
                  <option value="LAB_EVALUATION">LAB_EVALUATION</option>
                  <option value="RUBRIC">RUBRIC</option>
                </select>
              </div>
              <div>
                <label className="block text-[11px] font-bold uppercase text-slate-500 mb-1">Max Marks</label>
                <input
                  type="number"
                  min="1"
                  max="100"
                  step="0.5"
                  value={rubricForm.maxMarks}
                  onChange={(e) => setRubricForm({ ...rubricForm, maxMarks: e.target.value })}
                  className="w-full px-3 py-2 text-xs rounded-xl border border-slate-200"
                />
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3">
              <input
                value={rubricForm.notes}
                onChange={(e) => setRubricForm({ ...rubricForm, notes: e.target.value })}
                placeholder="Notes / OBE CO alignment..."
                className="flex-1 min-w-[240px] px-3 py-2 text-xs rounded-xl border border-slate-200"
              />
              <button
                type="submit"
                disabled={rubricBusy}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold"
              >
                <Sparkles className="w-3.5 h-3.5 text-emerald-300" />
                {rubricBusy ? 'Processing with AI...' : 'Generate Rubric Draft'}
              </button>
            </div>
          </form>

          {rubricDraft && (() => {
            const draftSum = Number(
              (rubricDraft.criteria || []).reduce((acc, c) => acc + Number(c.maxMarks || 0), 0).toFixed(2)
            );
            const targetMax = Number(rubricDraft.maxMarks || 0);
            const sumOk = Math.abs(draftSum - targetMax) <= 0.01;
            return (
              <div className="bg-emerald-50/70 border border-emerald-200 rounded-2xl p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="px-2.5 py-0.5 rounded-full bg-amber-100 border border-amber-300 text-amber-900 text-[10px] font-bold uppercase">
                      {rubricDraft.label || 'AI-generated draft'}
                    </span>
                    <input
                      aria-label="Draft Rubric Title"
                      value={rubricDraft.title}
                      onChange={(e) => setRubricDraft({ ...rubricDraft, title: e.target.value })}
                      className="px-3 py-1.5 text-xs font-bold rounded-lg border border-emerald-200 bg-white min-w-[260px]"
                    />
                  </div>
                  <div className="flex items-center gap-2">
                    <span className={`text-xs font-bold px-2.5 py-1 rounded-lg border ${sumOk ? 'bg-emerald-100 text-emerald-900 border-emerald-300' : 'bg-rose-100 text-rose-800 border-rose-300'}`}>
                      Criteria Sum: {draftSum} / {targetMax}
                    </span>
                    <button
                      type="button"
                      onClick={() => setRubricDraft(null)}
                      className="px-3 py-1.5 rounded-lg border border-slate-200 bg-white text-xs font-semibold"
                    >
                      Discard
                    </button>
                    <button
                      type="button"
                      disabled={!sumOk || rubricBusy}
                      onClick={handleSaveRubricTemplate}
                      className="inline-flex items-center gap-1 px-4 py-1.5 rounded-lg bg-emerald-700 hover:bg-emerald-800 disabled:opacity-50 text-white text-xs font-semibold"
                    >
                      <CheckCircle2 className="w-3.5 h-3.5" />
                      Save Rubric Template
                    </button>
                  </div>
                </div>

                <div className="space-y-2">
                  {(rubricDraft.criteria || []).map((c, idx) => (
                    <div key={idx} className="bg-white rounded-xl p-3 border border-emerald-100 grid grid-cols-1 md:grid-cols-12 gap-2 items-center">
                      <input
                        aria-label={`Criterion name ${idx + 1}`}
                        value={c.criterion}
                        onChange={(e) => {
                          const next = [...rubricDraft.criteria];
                          next[idx] = { ...next[idx], criterion: e.target.value };
                          setRubricDraft({ ...rubricDraft, criteria: next });
                        }}
                        className="md:col-span-4 px-2.5 py-1.5 text-xs rounded-lg border border-slate-200 font-semibold"
                      />
                      <input
                        value={c.description}
                        onChange={(e) => {
                          const next = [...rubricDraft.criteria];
                          next[idx] = { ...next[idx], description: e.target.value };
                          setRubricDraft({ ...rubricDraft, criteria: next });
                        }}
                        className="md:col-span-5 px-2.5 py-1.5 text-xs rounded-lg border border-slate-200"
                      />
                      <input
                        value={c.coTag}
                        onChange={(e) => {
                          const next = [...rubricDraft.criteria];
                          next[idx] = { ...next[idx], coTag: e.target.value };
                          setRubricDraft({ ...rubricDraft, criteria: next });
                        }}
                        className="md:col-span-1 px-2 py-1.5 text-xs rounded-lg border border-slate-200 text-center"
                      />
                      <input
                        aria-label={`Criterion marks ${idx + 1}`}
                        type="number"
                        step="0.5"
                        value={c.maxMarks}
                        onChange={(e) => {
                          const next = [...rubricDraft.criteria];
                          next[idx] = { ...next[idx], maxMarks: e.target.value };
                          setRubricDraft({ ...rubricDraft, criteria: next });
                        }}
                        className="md:col-span-2 px-2 py-1.5 text-xs rounded-lg border border-slate-200 text-center font-bold"
                      />
                    </div>
                  ))}
                </div>
              </div>
            );
          })()}

          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <h3 className="text-sm font-bold text-slate-900">Saved Rubric Templates ({rubrics.length})</h3>
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
              {rubrics.map((r) => (
                <div key={r.id} className="p-4 rounded-xl border border-slate-200 bg-slate-50/70 space-y-2.5">
                  <div className="flex items-center justify-between">
                    <span className="text-xs font-bold px-2 py-0.5 rounded bg-emerald-50 text-emerald-800 border border-emerald-200">
                      {r.assessmentType} · {r.maxMarks} Marks
                    </span>
                    <span className="text-[11px] font-semibold text-slate-500">{r.source}</span>
                  </div>
                  <h4 className="text-sm font-bold text-slate-900">{r.title}</h4>
                  <ul className="text-xs text-slate-600 space-y-1">
                    {(r.criteria || []).map((c, idx) => (
                      <li key={idx} className="flex justify-between">
                        <span>{c.criterion} ({c.coTag})</span>
                        <span className="font-semibold text-slate-800">{c.maxMarks} pts</span>
                      </li>
                    ))}
                  </ul>
                  <div className="pt-2 border-t border-slate-200 flex justify-end">
                    <button
                      type="button"
                      onClick={() => api.exportRubricXlsx(r.id)}
                      className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-white text-xs font-semibold"
                    >
                      <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-300" />
                      Download .xlsx Rubric
                    </button>
                  </div>
                </div>
              ))}
            </div>
          </div>
        </div>
      )}

      {subTab === 'chat' && (
        <div className="grid grid-cols-1 xl:grid-cols-4 gap-5">
          {/* Sessions Sidebar */}
          <div className="bg-white border border-slate-200 rounded-2xl p-4 shadow-sm space-y-3 h-[580px] flex flex-col">
            <div className="flex items-center justify-between">
              <span className="text-xs font-bold uppercase tracking-wider text-slate-500">Chat Sessions</span>
              <button onClick={handleNewSession} className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-[#0b2926] text-white text-[11px] font-semibold">
                <Plus className="w-3 h-3" /> New
              </button>
            </div>
            <div className="flex-1 overflow-y-auto space-y-1.5">
              {sessions.map((s) => (
                <div
                  key={s.sessionKey}
                  className={`p-2.5 rounded-xl border text-xs flex items-center justify-between cursor-pointer ${
                    activeSessionId === s.sessionKey
                      ? 'bg-emerald-50 border-emerald-300 text-emerald-950 font-semibold'
                      : 'bg-slate-50 border-slate-100 text-slate-700 hover:bg-slate-100'
                  }`}
                  onClick={() => setActiveSessionId(s.sessionKey)}
                >
                  <div className="min-w-0">
                    <div className="truncate">{s.title}</div>
                    <div className="text-[10px] text-slate-400">{s.courseCode}</div>
                  </div>
                  {s.sessionKey !== 'default-workspace' && (
                    <button
                      onClick={(e) => {
                        e.stopPropagation();
                        api.deleteChatSession(s.sessionKey).then(() => {
                          setActiveSessionId('default-workspace');
                          loadChat('default-workspace');
                        });
                      }}
                      className="text-slate-400 hover:text-rose-600"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  )}
                </div>
              ))}
            </div>
          </div>

          {/* Chat Pane */}
          <div className="xl:col-span-3 bg-white border border-slate-200 rounded-2xl shadow-sm flex flex-col h-[580px] overflow-hidden">
            <div className="px-5 py-3.5 bg-[#0b2926] text-white flex items-center justify-between">
              <div className="flex items-center gap-2.5">
                <Bot className="w-5 h-5 text-emerald-300" />
                <div>
                  <div className="text-sm font-bold">Acadex Context-Aware AI Agent</div>
                  <div className="text-[11px] text-emerald-200">Course Context: {selectedCourseCode} • Policy RAG • HITL Guarded</div>
                </div>
              </div>
            </div>

            <div className="px-4 py-2 bg-slate-50 border-b border-slate-100 flex items-center gap-2 overflow-x-auto">
              <Sparkles className="w-3.5 h-3.5 text-emerald-700 shrink-0" />
              {QUICK_PROMPTS.map((q) => (
                <button
                  key={q}
                  onClick={() => handleSend(q)}
                  className="shrink-0 text-xs px-2.5 py-1 rounded-full bg-white border border-slate-200 hover:border-emerald-400 text-slate-700"
                >
                  {q}
                </button>
              ))}
            </div>

            <div className="flex-1 overflow-y-auto p-5 space-y-4 bg-slate-50/40">
              {messages.map((m) => {
                const isUser = m.sender === 'USER';
                const meta = parseMeta(m);
                const hitl = meta.requiresConfirmation ? meta.confirmationPayload : null;
                const hitlState = handledHitl[m.id];

                return (
                  <div key={m.id} className={`flex ${isUser ? 'justify-end' : 'justify-start'}`}>
                    <div
                      className={`max-w-[85%] rounded-2xl px-4 py-3 text-sm leading-relaxed shadow-sm ${
                        isUser
                          ? 'bg-[#0b2926] text-white rounded-br-sm'
                          : 'bg-white border border-slate-200 text-slate-800 rounded-bl-sm'
                      }`}
                    >
                      {!isUser && m.actionSummary && (
                        <div className="mb-1.5 inline-block px-2 py-0.5 rounded bg-emerald-50 border border-emerald-200 text-emerald-800 text-[11px] font-semibold">
                          {m.actionSummary}
                        </div>
                      )}
                      <div className="whitespace-pre-wrap">{m.messageText}</div>

                      {hitl && (
                        <div className="mt-3 p-3.5 rounded-xl bg-amber-50 border border-amber-200 space-y-2">
                          <div className="flex items-center justify-between">
                            <span className="inline-flex items-center gap-1.5 text-xs font-bold text-amber-900">
                              <ShieldAlert className="w-4 h-4 text-amber-600" />
                              {hitl.title}
                            </span>
                            {hitlState && <span className="text-[11px] font-bold px-2 py-0.5 rounded bg-white border border-amber-200">{hitlState}</span>}
                          </div>
                          <p className="text-xs text-amber-900">{hitl.summary}</p>
                          {hitl.draftContent && (
                            <pre className="text-[11px] whitespace-pre-wrap bg-white border border-amber-200 rounded-lg p-2.5 font-sans text-slate-700">
                              {hitl.draftContent}
                            </pre>
                          )}
                          {!hitlState && (
                            <div className="flex gap-2 pt-1">
                              <button
                                onClick={() => handleHitl(m.id, hitl, true)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-emerald-700 text-white text-xs font-semibold"
                              >
                                <CheckCircle2 className="w-3.5 h-3.5" /> Confirm &amp; Execute
                              </button>
                              <button
                                onClick={() => handleHitl(m.id, hitl, false)}
                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg bg-white border border-slate-300 text-slate-700 text-xs font-medium"
                              >
                                <XCircle className="w-3.5 h-3.5" /> Cancel
                              </button>
                            </div>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                );
              })}
              <div ref={bottomRef} />
            </div>

            <form
              onSubmit={(e) => {
                e.preventDefault();
                handleSend();
              }}
              className="p-3.5 bg-white border-t border-slate-200 flex gap-2"
            >
              <input
                value={input}
                onChange={(e) => setInput(e.target.value)}
                placeholder={`Ask Acadex (Context: ${selectedCourseCode})...`}
                className="flex-1 px-4 py-2 text-sm rounded-xl border border-slate-200"
              />
              <button
                type="submit"
                disabled={sending || !input.trim()}
                className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] text-white text-sm font-semibold disabled:opacity-50"
              >
                <Send className="w-4 h-4 text-emerald-300" />
                Send
              </button>
            </form>
          </div>
        </div>
      )}

      {subTab === 'templates' && (
        <div className="space-y-4">
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex items-center justify-between">
            <div>
              <h2 className="text-lg font-bold text-slate-900">Assessment Templates &amp; Rubrics</h2>
              <p className="text-xs text-slate-500">Create quizzes, rubrics &amp; marking sheets and export as `.xlsx` or `.pdf`</p>
            </div>
            <button onClick={() => setShowAddTpl(!showAddTpl)} className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">
              <Plus className="w-4 h-4 text-emerald-300" /> New Template
            </button>
          </div>

          {showAddTpl && (
            <form onSubmit={handleCreateTemplate} className="bg-white border border-emerald-200 rounded-2xl p-5 shadow-sm grid grid-cols-1 md:grid-cols-4 gap-3">
              <input required placeholder="Template Title" value={tplForm.title} onChange={(e) => setTplForm({ ...tplForm, title: e.target.value })} className="md:col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input value={tplForm.courseCode} onChange={(e) => setTplForm({ ...tplForm, courseCode: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <select value={tplForm.assessmentType} onChange={(e) => setTplForm({ ...tplForm, assessmentType: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200">
                <option value="RUBRIC">RUBRIC</option>
                <option value="QUIZ">QUIZ</option>
                <option value="MIDTERM">MIDTERM</option>
                <option value="FINAL_EXAM">FINAL_EXAM</option>
              </select>
              <input type="number" value={tplForm.totalMarks} onChange={(e) => setTplForm({ ...tplForm, totalMarks: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input type="number" value={tplForm.durationMinutes} onChange={(e) => setTplForm({ ...tplForm, durationMinutes: e.target.value })} className="px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input value={tplForm.obeMapping} onChange={(e) => setTplForm({ ...tplForm, obeMapping: e.target.value })} className="md:col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input value={tplForm.q1} onChange={(e) => setTplForm({ ...tplForm, q1: e.target.value })} className="md:col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <input value={tplForm.q2} onChange={(e) => setTplForm({ ...tplForm, q2: e.target.value })} className="md:col-span-2 px-3 py-2 text-xs rounded-xl border border-slate-200" />
              <div className="md:col-span-4 flex justify-end gap-2">
                <button type="button" onClick={() => setShowAddTpl(false)} className="px-3 py-1.5 text-xs rounded-xl border border-slate-200">Cancel</button>
                <button type="submit" className="px-4 py-1.5 text-xs font-semibold rounded-xl bg-[#0b2926] text-white">Save Template</button>
              </div>
            </form>
          )}

          <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
            {templates.map((t) => (
              <div key={t.id} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold px-2 py-0.5 rounded bg-emerald-50 text-emerald-800">{t.templateCode}</span>
                  <span className="text-xs text-slate-500">{t.courseCode} • {t.assessmentType}</span>
                </div>
                <h3 className="text-base font-bold text-slate-900">{t.title}</h3>
                <p className="text-xs text-slate-500">{t.totalMarks} Marks • {t.durationMinutes} Mins • {t.obeMapping}</p>
                <div className="flex justify-end gap-2 pt-2 border-t border-slate-100">
                  <button onClick={() => api.exportTemplateXlsx(t.id)} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-emerald-200 bg-emerald-50 text-emerald-800 text-xs font-semibold">
                    <FileSpreadsheet className="w-3.5 h-3.5" /> Export .xlsx
                  </button>
                  <button onClick={() => api.exportTemplatePdf(t.id)} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">
                    <FileText className="w-3.5 h-3.5 text-emerald-300" /> Export .pdf
                  </button>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {subTab === 'policies' && (
        <div className="space-y-4">
          <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="text-base font-bold text-slate-900 flex items-center gap-2">
                  <BookMarked className="w-4 h-4 text-emerald-700" /> DIU Policy RAG (Exact Section Citations)
                </h2>
                <p className="text-xs text-slate-500">Returns exact `[DIU-POL-XX • Section Y.Z]` or &quot;Not found in uploaded university policy documents.&quot;</p>
              </div>
              <input ref={policyFileRef} type="file" accept=".txt,.md" onChange={handlePolicyUpload} className="hidden" />
              <button onClick={() => policyFileRef.current?.click()} className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-slate-200 text-xs font-semibold">
                <Upload className="w-3.5 h-3.5 text-emerald-700" /> Upload Policy (.txt/.md)
              </button>
            </div>
            <form onSubmit={handlePolicyRag} className="flex gap-2">
              <input value={ragQ} onChange={(e) => setRagQ(e.target.value)} placeholder="Ask policy question..." className="flex-1 px-3.5 py-2 text-xs rounded-xl border border-slate-200" />
              <button type="submit" className="px-4 py-2 rounded-xl bg-[#0b2926] text-white text-xs font-semibold">Ask Policy RAG</button>
            </form>
            {ragRes && (
              <div className={`p-3.5 rounded-xl border text-xs whitespace-pre-wrap ${ragRes.found ? 'bg-emerald-50 border-emerald-200 text-slate-800' : 'bg-amber-50 border-amber-200 text-amber-900 font-semibold'}`}>
                {ragRes.answer}
              </div>
            )}
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
            {policies.map((p) => (
              <div key={p.id} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-2">
                <div className="flex items-center justify-between">
                  <span className="font-mono text-xs font-bold px-2 py-0.5 rounded bg-emerald-50 text-emerald-800">{p.docCode}</span>
                  <span className="text-xs text-slate-400">{p.effectiveTerm}</span>
                </div>
                <h3 className="text-sm font-bold text-slate-900">{p.title}</h3>
                <p className="text-xs text-slate-600 whitespace-pre-wrap leading-relaxed">{p.content}</p>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
