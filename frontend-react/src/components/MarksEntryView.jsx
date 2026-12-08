import React, { useEffect, useState } from 'react';
import { AlertCircle, CheckCircle2, ClipboardEdit, Download, FileSpreadsheet, Save } from 'lucide-react';
import { api } from '../api/client';
import { EmptyState, LoadingState } from './ui/SharedUI';

function computeGrade(total) {
  if (total >= 80) return { letter: 'A+', gp: '4.00' };
  if (total >= 75) return { letter: 'A', gp: '3.75' };
  if (total >= 70) return { letter: 'A-', gp: '3.50' };
  if (total >= 65) return { letter: 'B+', gp: '3.25' };
  if (total >= 60) return { letter: 'B', gp: '3.00' };
  if (total >= 55) return { letter: 'B-', gp: '2.75' };
  if (total >= 50) return { letter: 'C+', gp: '2.50' };
  if (total >= 45) return { letter: 'C', gp: '2.25' };
  if (total >= 40) return { letter: 'D', gp: '2.00' };
  return { letter: 'F', gp: '0.00' };
}

export default function MarksEntryView({ courseCode, course, notify, onMutated }) {
  const [sections, setSections] = useState([]);
  const [sectionId, setSectionId] = useState('');
  const [sectionMeta, setSectionMeta] = useState(null);
  const [assessmentType, setAssessmentType] = useState('ALL');
  const [plan, setPlan] = useState({ quiz: 15, assignment: 5, midterm: 25, finalExam: 40, presentation: 8, attendance: 7 });
  const [rows, setRows] = useState([]);
  const [loading, setLoading] = useState(true);
  const [errorBanner, setErrorBanner] = useState('');
  const [savingId, setSavingId] = useState(null);
  const [savingBatch, setSavingBatch] = useState(false);

  const loadEntryGrid = async (targetSectionId = null, targetCourseCode = courseCode) => {
    setLoading(true);
    setErrorBanner('');
    try {
      const data = await api.getMarksEntry({
        sectionId: targetSectionId || undefined,
        courseCode: !targetSectionId ? targetCourseCode : undefined,
        assessmentType,
      });
      setSections(data.sections || []);
      setSectionMeta(data.section || null);
      if (data.section?.sectionId) {
        setSectionId(String(data.section.sectionId));
      }
      if (data.plan) setPlan(data.plan);

      const loaded = (data.students || []).map((stu) => ({
        studentRegId: stu.studentRegId,
        fullName: stu.fullName,
        quiz: Number(stu.quiz ?? 0),
        assignment: Number(stu.assignment ?? 0),
        midterm: Number(stu.midterm ?? 0),
        finalExam: Number(stu.finalExam ?? 0),
        presentation: Number(stu.presentation ?? 0),
        attendance: Number(stu.attendance ?? 0),
        labTask: Number(stu.labTask ?? 0),
        labReport: Number(stu.labReport ?? 0),
        labPerformance: Number(stu.labPerformance ?? 0),
        labEvaluation: Number(stu.labEvaluation ?? 0),
        remarks: stu.remarks || '',
        dirty: false,
      }));
      setRows(loaded);
    } catch (e) {
      setErrorBanner(e.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadEntryGrid(null, courseCode);
  }, [courseCode]);

  const updateCell = (idx, field, val) => {
    setErrorBanner('');
    setRows((prev) =>
      prev.map((r, i) => (i === idx ? { ...r, [field]: val, dirty: true } : r))
    );
  };

  const validateRow = (row) => {
    const checks = [
      ['Quiz', Number(row.quiz), Number(plan.quiz)],
      ['Assignment', Number(row.assignment), Number(plan.assignment)],
      ['Midterm', Number(row.midterm), Number(plan.midterm)],
      ['Final', Number(row.finalExam), Number(plan.finalExam)],
      ['Presentation', Number(row.presentation), Number(plan.presentation)],
      ['Attendance', Number(row.attendance), Number(plan.attendance)],
    ];
    for (const [label, v, max] of checks) {
      if (Number.isNaN(v) || v < 0 || v > max) {
        return `${label} mark (${v}) for ${row.studentRegId} must be between 0 and ${max}.`;
      }
    }
    return null;
  };

  const toRowPayload = (r, idx) => ({
    rowNumber: idx + 1,
    studentRegId: r.studentRegId,
    quiz: Number(r.quiz),
    assignment: Number(r.assignment),
    midterm: Number(r.midterm),
    finalExam: Number(r.finalExam),
    presentation: Number(r.presentation),
    attendance: Number(r.attendance),
    labTask: Number(r.labTask || 0),
    labReport: Number(r.labReport || 0),
    labPerformance: Number(r.labPerformance || 0),
    labEvaluation: Number(r.labEvaluation || 0),
    remarks: r.remarks,
  });

  const saveRow = async (row, idx) => {
    const err = validateRow(row);
    if (err) {
      setErrorBanner(err);
      notify(err, 'error');
      return;
    }
    setSavingId(row.studentRegId);
    setErrorBanner('');
    try {
      await api.saveMarksEntry({
        sectionId: sectionMeta?.sectionId || Number(sectionId),
        courseCode: sectionMeta?.courseCode || courseCode,
        assessmentType: 'ALL',
        rows: [toRowPayload(row, idx)],
      });
      await loadEntryGrid(sectionMeta?.sectionId, sectionMeta?.courseCode);
      onMutated?.();
      notify(`Saved marks for ${row.fullName} (${row.studentRegId})`);
    } catch (e) {
      setErrorBanner(e.message);
      notify(e.message, 'error');
    } finally {
      setSavingId(null);
    }
  };

  const saveAllRows = async () => {
    for (const r of rows) {
      const err = validateRow(r);
      if (err) {
        setErrorBanner(err);
        notify(err, 'error');
        return;
      }
    }
    setSavingBatch(true);
    setErrorBanner('');
    try {
      const res = await api.saveMarksEntry({
        sectionId: sectionMeta?.sectionId || Number(sectionId),
        courseCode: sectionMeta?.courseCode || courseCode,
        assessmentType: 'ALL',
        rows: rows.map((r, idx) => toRowPayload(r, idx)),
      });
      await loadEntryGrid(sectionMeta?.sectionId, sectionMeta?.courseCode);
      onMutated?.();
      notify(`Saved all ${res.savedCount} student record(s) in ${res.courseCode} Sec ${res.sectionName}.`);
    } catch (e) {
      setErrorBanner(e.message);
      notify(e.message, 'error');
    } finally {
      setSavingBatch(false);
    }
  };

  const activeFields = [
    ['quiz', 'Quiz', plan.quiz, 'QUIZ'],
    ['assignment', 'Asgn', plan.assignment, 'ASSIGNMENT'],
    ['midterm', 'Mid', plan.midterm, 'MIDTERM'],
    ['finalExam', 'Final', plan.finalExam, 'FINAL_EXAM'],
    ['presentation', 'Pres', plan.presentation, 'PRESENTATION'],
    ['attendance', 'Att', plan.attendance, 'ATTENDANCE'],
  ].filter(([, , , typeKey]) => assessmentType === 'ALL' || assessmentType === typeKey);

  return (
    <div className="space-y-5">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h2 className="text-lg font-bold text-slate-900 flex items-center gap-2">
              <ClipboardEdit className="w-5 h-5 text-emerald-700" />
              Centralized Marks Entry — {sectionMeta?.courseCode || courseCode} (Sec {sectionMeta?.sectionName || course?.section || 'B2'})
            </h2>
            <p className="text-xs text-slate-500 mt-0.5">
              {sectionMeta?.courseTitle || course?.title} • Showing only registered students enrolled in this section
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              onClick={() => api.exportMarksXlsx(sectionMeta?.courseCode || courseCode, sectionMeta?.sectionId)}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
            >
              <FileSpreadsheet className="w-3.5 h-3.5 text-emerald-700" />
              Export Excel
            </button>
            <button
              type="button"
              onClick={() => api.exportMarksCsv(sectionMeta?.courseCode || courseCode, sectionMeta?.sectionId)}
              className="inline-flex items-center gap-1.5 px-3 py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
            >
              <Download className="w-3.5 h-3.5" />
              Export CSV
            </button>
            <button
              type="button"
              onClick={saveAllRows}
              disabled={savingBatch || rows.length === 0}
              className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold"
            >
              <Save className="w-3.5 h-3.5 text-emerald-300" />
              {savingBatch ? 'Saving All...' : 'Save All Section Marks'}
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 md:grid-cols-3 gap-3 pt-2 border-t border-slate-100">
          <div>
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500 mb-1">
              Section
            </label>
            <select
              aria-label="Marks Section Select"
              value={sectionId}
              onChange={(e) => {
                setSectionId(e.target.value);
                loadEntryGrid(e.target.value, null);
              }}
              className="w-full px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
            >
              {sections.map((s) => (
                <option key={s.sectionId} value={s.sectionId}>
                  {s.courseCode} — Sec {s.sectionName} ({s.semester}) [{s.courseType}]
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500 mb-1">
              Assessment Column Focus
            </label>
            <select
              aria-label="Assessment Type Focus"
              value={assessmentType}
              onChange={(e) => setAssessmentType(e.target.value)}
              className="w-full px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
            >
              <option value="ALL">All Theory Components</option>
              <option value="QUIZ">Quiz ({plan.quiz})</option>
              <option value="ASSIGNMENT">Assignment ({plan.assignment})</option>
              <option value="MIDTERM">Midterm ({plan.midterm})</option>
              <option value="FINAL_EXAM">Final-Term ({plan.finalExam})</option>
              <option value="PRESENTATION">Presentation ({plan.presentation})</option>
              <option value="ATTENDANCE">Attendance ({plan.attendance})</option>
            </select>
          </div>

          <div className="flex items-end">
            <div className="w-full inline-flex items-center gap-2 px-3 py-2 rounded-xl bg-emerald-50 border border-emerald-200 text-xs font-medium text-emerald-800">
              <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
              <span className="truncate">
                Plan: Q {plan.quiz} • Asgn {plan.assignment} • Mid {plan.midterm} • Fin {plan.finalExam} • Pres {plan.presentation} • Att {plan.attendance}
              </span>
            </div>
          </div>
        </div>
      </div>

      {errorBanner && (
        <div className="p-4 rounded-2xl bg-rose-50 border border-rose-200 flex items-center gap-2.5 text-sm font-medium text-rose-800">
          <AlertCircle className="w-5 h-5 text-rose-600 shrink-0" />
          <span>{errorBanner}</span>
        </div>
      )}

      {loading ? (
        <LoadingState message="Loading registered students in section..." />
      ) : rows.length === 0 ? (
        <EmptyState
          title="No enrolled students"
          message="This section has zero registered students enrolled in MySQL."
        />
      ) : (
        <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-sm text-left">
              <thead className="bg-slate-50 border-b border-slate-200 text-[11px] uppercase tracking-wider text-slate-500">
                <tr>
                  <th className="px-4 py-3.5">Student ID</th>
                  <th className="px-4 py-3.5">Student Name</th>
                  {activeFields.map(([field, label, maxVal]) => (
                    <th key={field} className="px-2 py-3.5 text-center">
                      {label} ({maxVal})
                    </th>
                  ))}
                  <th className="px-3 py-3.5 text-center">Total</th>
                  <th className="px-3 py-3.5 text-center">DIU Grade</th>
                  <th className="px-4 py-3.5 text-right">Save</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {rows.map((r, idx) => {
                  const total = Number(
                    (
                      Number(r.quiz || 0) +
                      Number(r.assignment || 0) +
                      Number(r.midterm || 0) +
                      Number(r.finalExam || 0) +
                      Number(r.presentation || 0) +
                      Number(r.attendance || 0)
                    ).toFixed(2)
                  );
                  const { letter, gp } = computeGrade(total);
                  const invalid = Boolean(validateRow(r));
                  return (
                    <tr key={r.studentRegId} className={invalid ? 'bg-rose-50/60' : 'hover:bg-slate-50/70'}>
                      <td className="px-4 py-3 font-mono text-xs font-semibold text-slate-700">{r.studentRegId}</td>
                      <td className="px-4 py-3 font-medium text-slate-900">{r.fullName}</td>
                      {activeFields.map(([field, , maxVal]) => {
                        const val = Number(r[field]);
                        const badCell = Number.isNaN(val) || val < 0 || val > Number(maxVal);
                        return (
                          <td key={field} className="px-2 py-2.5 text-center">
                            <input
                              type="number"
                              step="0.5"
                              value={r[field]}
                              onChange={(e) => updateCell(idx, field, e.target.value)}
                              className={`w-16 px-2 py-1.5 text-center text-xs font-semibold rounded-lg border focus:outline-none focus:ring-2 ${
                                badCell
                                  ? 'border-rose-400 bg-rose-50 text-rose-700 focus:ring-rose-200'
                                  : 'border-slate-200 bg-white focus:border-emerald-600 focus:ring-emerald-500/20'
                              }`}
                            />
                          </td>
                        );
                      })}
                      <td className="px-3 py-3 text-center font-bold text-slate-900">{total}</td>
                      <td className="px-3 py-3 text-center">
                        <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-50 text-emerald-800 border border-emerald-200">
                          {letter} ({gp})
                        </span>
                      </td>
                      <td className="px-4 py-3 text-right">
                        <button
                          onClick={() => saveRow(r, idx)}
                          disabled={savingId === r.studentRegId}
                          className="inline-flex items-center gap-1 px-3 py-1.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold transition"
                        >
                          <Save className="w-3.5 h-3.5" />
                          {savingId === r.studentRegId ? 'Saving' : 'Save'}
                        </button>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}
