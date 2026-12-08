import React, { useEffect, useRef, useState } from 'react';
import {
  AlertTriangle,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Download,
  FileSpreadsheet,
  Image,
  UploadCloud,
  X,
  XCircle,
} from 'lucide-react';
import { api } from '../api/client';
import { ErrorBanner } from './ui/SharedUI';

const ASSESSMENT_OPTIONS = [
  { value: 'ALL', label: 'All Columns (Consolidated Sheet)' },
  { value: 'QUIZ', label: 'Quiz' },
  { value: 'ASSIGNMENT', label: 'Assignment' },
  { value: 'MIDTERM', label: 'Midterm' },
  { value: 'PRESENTATION', label: 'Presentation' },
  { value: 'ATTENDANCE', label: 'Attendance' },
  { value: 'FINAL_EXAM', label: 'Final-Term Exam' },
  { value: 'LAB_TASK', label: 'Lab Task' },
  { value: 'LAB_REPORT', label: 'Lab Report' },
  { value: 'LAB_PERFORMANCE', label: 'Lab Performance' },
  { value: 'LAB_EVALUATION', label: 'Lab Evaluation' },
  { value: 'LAB_FINAL', label: 'Lab Final' },
];

export default function AutoUploadMarksView({ courses, selectedCourseCode, notify, onMutated }) {
  const [sections, setSections] = useState([]);
  const [sectionId, setSectionId] = useState('');
  const [targetCourse, setTargetCourse] = useState(selectedCourseCode || 'SE 331');
  const [assessmentType, setAssessmentType] = useState('ALL');
  const [selectedFile, setSelectedFile] = useState(null);
  const [dragActive, setDragActive] = useState(false);
  const [showOcrHint, setShowOcrHint] = useState(false);
  const [ocrHint, setOcrHint] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [confirming, setConfirming] = useState(false);
  const [errorMsg, setErrorMsg] = useState('');
  const [previewReport, setPreviewReport] = useState(null);
  const [showConfirmModal, setShowConfirmModal] = useState(false);
  const [commitResult, setCommitResult] = useState(null);
  const fileRef = useRef(null);

  useEffect(() => {
    api
      .getMarksEntry({ courseCode: selectedCourseCode || targetCourse })
      .then((res) => {
        setSections(res.sections || []);
        if (res.section?.sectionId) {
          setSectionId(String(res.section.sectionId));
          setTargetCourse(res.section.courseCode);
        }
      })
      .catch(() => {});
  }, [selectedCourseCode]);

  const handleSectionChange = (newId) => {
    setSectionId(newId);
    const sec = sections.find((s) => String(s.sectionId) === String(newId));
    if (sec) setTargetCourse(sec.courseCode);
  };

  const handleSampleCsv = async () => {
    try {
      await api.exportMarksCsv(targetCourse, sectionId);
      notify('Downloaded section CSV template for round-trip upload');
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleSampleExcel = async () => {
    try {
      await api.exportMarksXlsx(targetCourse, sectionId);
      notify('Downloaded section Excel (.xlsx) template');
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleGenerateSampleImage = async () => {
    try {
      const grid = await api.getMarksEntry({ sectionId, courseCode: targetCourse });
      const canvas = document.createElement('canvas');
      canvas.width = 720;
      canvas.height = 360;
      const ctx = canvas.getContext('2d');
      ctx.fillStyle = '#ffffff';
      ctx.fillRect(0, 0, canvas.width, canvas.height);
      ctx.fillStyle = '#0b2926';
      ctx.font = 'bold 18px sans-serif';
      ctx.fillText(`Acadex Handwritten Marks Sheet — ${targetCourse}`, 24, 38);
      ctx.fillStyle = '#334155';
      ctx.font = '13px monospace';
      (grid.students || []).slice(0, 8).forEach((s, i) => {
        ctx.fillText(
          `${s.studentRegId}  Q:${s.quiz} A:${s.assignment} M:${s.midterm} P:${s.presentation} Att:${s.attendance}`,
          24,
          75 + i * 32
        );
      });
      canvas.toBlob((blob) => {
        if (!blob) return;
        const samplePng = new File([blob], `${targetCourse.replace(/\s+/g, '_')}_Sheet.png`, {
          type: 'image/png',
        });
        setSelectedFile(samplePng);
        notify('Attached sample .png marks sheet for Mock OCR preview');
      });
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleDrop = (e) => {
    e.preventDefault();
    setDragActive(false);
    const f = e.dataTransfer?.files?.[0];
    if (f) {
      setSelectedFile(f);
      setErrorMsg('');
    }
  };

  const handleValidatePreview = async () => {
    if (submitting) return;
    if (!selectedFile) {
      setErrorMsg('Please select an .xlsx, .xls, .csv, .pdf, .png, or .jpg marks sheet first.');
      return;
    }
    setSubmitting(true);
    setErrorMsg('');
    setCommitResult(null);
    try {
      const report = await api.previewMarksUpload({
        sectionId,
        courseCode: targetCourse,
        assessmentType,
        file: selectedFile,
        ocrHint,
      });
      setPreviewReport(report);
      if (report.valid) {
        setShowConfirmModal(true);
        notify(`Validated ${report.validCount} row(s) cleanly. Review Consolidated Preview before saving.`);
      } else {
        notify(`Validation found ${report.errorCount} error(s). Nothing was saved to MySQL.`, 'error');
      }
    } catch (err) {
      setErrorMsg(err.message);
      notify(err.message, 'error');
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmCommit = async () => {
    if (!previewReport || confirming) return;
    setConfirming(true);
    setErrorMsg('');
    try {
      const validRows = (previewReport.rows || [])
        .filter((r) => r.valid)
        .map((r) => ({
          rowNumber: r.rowNumber,
          studentRegId: r.studentRegId,
          quiz: r.quiz,
          assignment: r.assignment,
          midterm: r.midterm,
          finalExam: r.finalExam,
          presentation: r.presentation,
          attendance: r.attendance,
          labTask: r.labTask,
          labReport: r.labReport,
          labPerformance: r.labPerformance,
          labEvaluation: r.labEvaluation,
          remarks: r.remarks,
        }));

      const saved = await api.confirmMarksSave({
        sectionId: previewReport.sectionId,
        courseCode: previewReport.courseCode,
        assessmentType: previewReport.assessmentType,
        mode: previewReport.mode,
        rows: validRows,
      });
      setCommitResult(saved);
      setShowConfirmModal(false);
      onMutated?.();
      notify(`Committed ${saved.savedCount} mark record(s) to MySQL and logged audit entry.`);
    } catch (err) {
      setErrorMsg(err.message);
      notify(err.message, 'error');
    } finally {
      setConfirming(false);
    }
  };

  return (
    <div className="grid grid-cols-1 xl:grid-cols-12 gap-6">
      {/* Left Column: Multi-Format Upload & Configuration */}
      <div className="xl:col-span-6 bg-white border border-slate-200 rounded-2xl p-6 shadow-sm space-y-5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold text-slate-900">Multi-Format Marks Upload</h2>
            <p className="text-xs text-slate-500">
              Upload `.xlsx`, `.xls`, `.csv`, `.pdf`, or `.png`/`.jpg` sheets with deterministic row validation &amp; faculty confirmation
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={handleSampleExcel}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-emerald-200 bg-emerald-50 hover:bg-emerald-100 text-xs font-semibold text-emerald-800"
            >
              <Download className="w-3.5 h-3.5" />
              Export Excel
            </button>
            <button
              type="button"
              onClick={handleSampleCsv}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
            >
              <FileSpreadsheet className="w-3.5 h-3.5" />
              Export CSV
            </button>
            <button
              type="button"
              onClick={handleGenerateSampleImage}
              className="inline-flex items-center gap-1 px-2.5 py-1.5 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
            >
              <Image className="w-3.5 h-3.5" />
              Sample PNG
            </button>
          </div>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
          <div>
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500 mb-1.5">
              Target Course &amp; Section
            </label>
            <select
              aria-label="Upload Target Section"
              value={sectionId}
              onChange={(e) => handleSectionChange(e.target.value)}
              className="w-full px-3 py-2.5 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
            >
              {sections.map((s) => (
                <option key={s.sectionId} value={s.sectionId}>
                  {s.courseCode} — Sec {s.sectionName} ({s.semester})
                </option>
              ))}
              {sections.length === 0 && courses.map((c) => (
                <option key={c.code} value="">
                  {c.code} - {c.title}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label className="block text-[11px] font-bold uppercase tracking-wider text-slate-500 mb-1.5">
              Assessment Type Scope
            </label>
            <select
              aria-label="Upload Assessment Type"
              value={assessmentType}
              onChange={(e) => setAssessmentType(e.target.value)}
              className="w-full px-3 py-2.5 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
            >
              {ASSESSMENT_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>
        </div>

        {errorMsg && <ErrorBanner message={errorMsg} />}

        {/* Multi-Format Drag and Drop Zone */}
        <div
          onDragOver={(e) => {
            e.preventDefault();
            setDragActive(true);
          }}
          onDragLeave={() => setDragActive(false)}
          onDrop={handleDrop}
          onClick={() => fileRef.current?.click()}
          className={`cursor-pointer border-2 border-dashed rounded-2xl p-7 text-center transition ${
            dragActive
              ? 'border-emerald-500 bg-emerald-50/70'
              : 'border-slate-300 hover:border-emerald-500 hover:bg-slate-50'
          }`}
        >
          <input
            ref={fileRef}
            type="file"
            accept=".xlsx,.xls,.csv,.pdf,.png,.jpg,.jpeg"
            onChange={(e) => {
              setSelectedFile(e.target.files?.[0] || null);
              setErrorMsg('');
            }}
            className="hidden"
          />
          <UploadCloud className="w-9 h-9 text-emerald-600 mx-auto mb-2.5" />
          <p className="text-sm font-semibold text-slate-800">
            {selectedFile ? selectedFile.name : 'Drop .xlsx, .xls, .csv, .pdf, or .png/.jpg sheet here'}
          </p>
          <p className="text-xs text-slate-400 mt-1">
            Step 1: Validates registered section IDs and marks bounds without writing to MySQL
          </p>
          {selectedFile && (
            <button
              type="button"
              onClick={(e) => {
                e.stopPropagation();
                setSelectedFile(null);
              }}
              className="mt-2 text-xs text-rose-600 font-medium underline"
            >
              Clear selected file
            </button>
          )}
        </div>

        {/* Optional OCR Override / Helper for Photo Sheets */}
        <div className="border border-slate-200 rounded-xl overflow-hidden">
          <button
            type="button"
            onClick={() => setShowOcrHint(!showOcrHint)}
            className="w-full px-4 py-2.5 bg-slate-50 flex items-center justify-between text-xs font-semibold text-slate-700"
          >
            <span>Optional Image OCR Transcription Override</span>
            {showOcrHint ? <ChevronDown className="w-4 h-4" /> : <ChevronRight className="w-4 h-4" />}
          </button>
          {showOcrHint && (
            <div className="p-3.5 space-y-2 bg-white">
              <textarea
                rows={3}
                value={ocrHint}
                onChange={(e) => setOcrHint(e.target.value)}
                placeholder="Optional: paste transcribed lines (e.g. 241-35-459 quiz=14 assignment=5 midterm=23 presentation=7.5 attendance=7)"
                className="w-full px-3 py-2 text-xs font-mono rounded-xl border border-slate-200"
              />
            </div>
          )}
        </div>

        <button
          type="button"
          disabled={submitting}
          onClick={handleValidatePreview}
          className="w-full py-3 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-sm font-semibold transition flex items-center justify-center gap-2"
        >
          <UploadCloud className="w-4 h-4 text-emerald-300" />
          {submitting ? 'Parsing & Validating...' : 'Upload & Validate Preview'}
        </button>
      </div>

      {/* Right Column: Row-by-Row Validation Table & Outcome */}
      <div className="xl:col-span-6 bg-white border border-slate-200 rounded-2xl p-6 shadow-sm flex flex-col space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100">
          <div>
            <h3 className="text-base font-bold text-slate-900">Row-by-Row Validation &amp; Preview</h3>
            <p className="text-xs text-slate-500">
              {previewReport
                ? `${previewReport.courseCode} (${previewReport.mode}) — Valid: ${previewReport.validCount} • Errors: ${previewReport.errorCount}`
                : 'Upload a sheet to inspect row-level validation before committing to MySQL'}
            </p>
          </div>
          {previewReport?.valid && !commitResult && (
            <button
              type="button"
              onClick={() => setShowConfirmModal(true)}
              className="px-3.5 py-1.5 rounded-xl bg-emerald-600 hover:bg-emerald-700 text-white text-xs font-semibold"
            >
              Open Confirm Modal
            </button>
          )}
        </div>

        {previewReport?.parserNotice && (
          <div className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900 flex items-center gap-2">
            <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" />
            <span>{previewReport.parserNotice}</span>
          </div>
        )}

        {previewReport?.validationErrors?.length > 0 && (
          <div className="p-3.5 rounded-xl bg-rose-50 border border-rose-200 space-y-1.5">
            <div className="text-xs font-bold text-rose-800">
              Validation Failed ({previewReport.validationErrors.length} error row(s)) — Nothing Saved to MySQL
            </div>
            {previewReport.validationErrors.map((ve, idx) => (
              <div key={idx} className="text-xs text-rose-700">
                <span className="font-mono font-bold">Row {ve.rowNumber} ({ve.studentRegId}):</span> {ve.error}
              </div>
            ))}
          </div>
        )}

        {commitResult && (
          <div className="p-3.5 rounded-xl bg-emerald-50 border border-emerald-200 text-xs text-emerald-900 flex items-center justify-between gap-2">
            <span className="font-semibold">
              Committed {commitResult.savedCount} row(s) ({commitResult.updated} updated, {commitResult.created} created) to MySQL &amp; Audit Logs.
            </span>
            <CheckCircle2 className="w-4 h-4 text-emerald-600 shrink-0" />
          </div>
        )}

        <div className="flex-1 overflow-x-auto">
          <table className="w-full text-xs text-left">
            <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase">
              <tr>
                <th className="px-3 py-2.5">Row</th>
                <th className="px-3 py-2.5">Student ID</th>
                <th className="px-3 py-2.5">Name</th>
                <th className="px-3 py-2.5 text-center">Status</th>
                <th className="px-3 py-2.5 text-center">Projected Total</th>
                <th className="px-3 py-2.5">Validation Detail</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {(previewReport?.rows || []).map((row, idx) => (
                <tr key={`${row.studentRegId}-${idx}`} className={row.valid ? '' : 'bg-rose-50/50'}>
                  <td className="px-3 py-2.5 font-mono text-slate-500">#{row.rowNumber}</td>
                  <td className="px-3 py-2.5 font-mono font-semibold text-slate-700">{row.studentRegId}</td>
                  <td className="px-3 py-2.5 text-slate-900">{row.studentName || '—'}</td>
                  <td className="px-3 py-2.5 text-center">
                    <span
                      className={`inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] font-bold ${
                        row.valid
                          ? 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                          : 'bg-rose-50 text-rose-700 border border-rose-200'
                      }`}
                    >
                      {row.valid ? <CheckCircle2 className="w-3 h-3" /> : <XCircle className="w-3 h-3" />}
                      {row.valid ? row.action : 'INVALID'}
                    </span>
                  </td>
                  <td className="px-3 py-2.5 text-center font-semibold">
                    {row.valid ? `${row.projectedTotal} (${row.projectedLetterGrade})` : '—'}
                  </td>
                  <td className="px-3 py-2.5 text-slate-600">
                    {row.error || `Prev ${row.previousTotal} -> New ${row.projectedTotal}`}
                  </td>
                </tr>
              ))}
              {(!previewReport?.rows || previewReport.rows.length === 0) && (
                <tr>
                  <td colSpan={6} className="px-4 py-12 text-center text-xs text-slate-400">
                    Upload an Excel, CSV, PDF, or image sheet on the left to inspect validation &amp; preview.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>

      {/* Consolidated Preview & Confirm Modal */}
      {showConfirmModal && previewReport && (
        <div className="fixed inset-0 z-50 bg-slate-900/50 flex items-center justify-center p-4">
          <div className="bg-white rounded-2xl max-w-4xl w-full max-h-[90vh] overflow-y-auto shadow-2xl border border-slate-200 p-6 space-y-5">
            <div className="flex items-start justify-between gap-3">
              <div>
                <div className="text-xs font-bold uppercase tracking-wider text-emerald-700">
                  Consolidated Preview &amp; Confirm · {previewReport.courseCode} Sec {previewReport.sectionName}
                </div>
                <h3 className="text-lg font-bold text-slate-900 mt-0.5">
                  Review {previewReport.validCount} Validated Row(s) ({previewReport.mode})
                </h3>
                <p className="text-xs text-slate-500">
                  No changes have been saved to MySQL yet. Click Cancel to discard or Confirm &amp; Save to commit atomically.
                </p>
              </div>
              <button
                onClick={() => setShowConfirmModal(false)}
                className="p-1.5 rounded-lg hover:bg-slate-100 text-slate-500"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {previewReport.parserNotice && (
              <div className="p-3 rounded-xl bg-amber-50 border border-amber-200 text-xs text-amber-900">
                {previewReport.parserNotice}
              </div>
            )}

            <div className="overflow-x-auto border border-slate-200 rounded-xl">
              <table className="w-full text-xs text-left">
                <thead className="bg-slate-50 text-slate-500 uppercase border-b border-slate-200">
                  <tr>
                    <th className="px-3 py-2.5">Student ID</th>
                    <th className="px-3 py-2.5">Name</th>
                    <th className="px-2 py-2.5 text-center">Quiz</th>
                    <th className="px-2 py-2.5 text-center">Asgn</th>
                    <th className="px-2 py-2.5 text-center">Mid</th>
                    <th className="px-2 py-2.5 text-center">Pres</th>
                    <th className="px-2 py-2.5 text-center">Att</th>
                    <th className="px-2 py-2.5 text-center">Final</th>
                    <th className="px-3 py-2.5 text-center">Total (Grade)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {previewReport.rows.map((r, i) => (
                    <tr key={i}>
                      <td className="px-3 py-2 font-mono font-semibold">{r.studentRegId}</td>
                      <td className="px-3 py-2 font-medium">{r.studentName}</td>
                      <td className="px-2 py-2 text-center">{r.quiz}</td>
                      <td className="px-2 py-2 text-center">{r.assignment}</td>
                      <td className="px-2 py-2 text-center">{r.midterm}</td>
                      <td className="px-2 py-2 text-center">{r.presentation}</td>
                      <td className="px-2 py-2 text-center">{r.attendance}</td>
                      <td className="px-2 py-2 text-center">{r.finalExam}</td>
                      <td className="px-3 py-2 text-center font-bold text-emerald-800">
                        {r.projectedTotal} ({r.projectedLetterGrade})
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="flex flex-wrap items-center justify-end gap-3 pt-2">
              <button
                type="button"
                onClick={() => setShowConfirmModal(false)}
                className="px-4 py-2 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-semibold text-slate-700"
              >
                Cancel (Save Nothing)
              </button>
              <button
                type="button"
                disabled={confirming || !previewReport.valid}
                onClick={handleConfirmCommit}
                className="px-5 py-2.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold flex items-center gap-2"
              >
                <CheckCircle2 className="w-4 h-4 text-emerald-300" />
                {confirming ? 'Committing to MySQL...' : 'Confirm & Save to MySQL'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
