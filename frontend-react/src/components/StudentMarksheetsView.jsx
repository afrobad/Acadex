import React, { useEffect, useState } from 'react';
import { FileSpreadsheet, FileText, Search } from 'lucide-react';
import { api } from '../api/client';

export default function StudentMarksheetsView({ courseCode, course, notify }) {
  const [marks, setMarks] = useState([]);
  const [plan, setPlan] = useState(null);
  const [search, setSearch] = useState('');

  useEffect(() => {
    if (!courseCode) return;
    Promise.all([api.getMarks(courseCode), api.getCoursePlan(courseCode)])
      .then(([m, p]) => {
        setMarks(m);
        setPlan(p);
      })
      .catch((e) => notify(e.message, 'error'));
  }, [courseCode]);

  const filtered = marks.filter((m) => {
    if (!search.trim()) return true;
    const q = search.trim().toLowerCase();
    return (
      m.student?.studentId?.toLowerCase().includes(q) ||
      m.student?.fullName?.toLowerCase().includes(q)
    );
  });

  const handleExportXlsx = async () => {
    try {
      await api.exportMarksXlsx(courseCode);
      notify(`Exported ${courseCode} Excel marksheet`);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  const handleExportPdf = async () => {
    try {
      await api.exportMarksPdf(courseCode);
      notify(`Exported ${courseCode} PDF marksheet`);
    } catch (e) {
      notify(e.message, 'error');
    }
  };

  return (
    <div className="space-y-5">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-bold text-slate-900">Student Marksheets — {courseCode}</h2>
          <p className="text-xs text-slate-500 mt-0.5">
            {course?.title} • Consolidated DIU Software Engineering grade sheet
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2.5">
          <div className="relative">
            <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
            <input
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search by Student ID or Name..."
              className="pl-9 pr-3 py-2 text-xs rounded-xl border border-slate-200 w-56 focus:outline-none focus:ring-2 focus:ring-emerald-500/20"
            />
          </div>
          <button
            onClick={handleExportXlsx}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl border border-emerald-200 bg-emerald-50 hover:bg-emerald-100 text-xs font-semibold text-emerald-800 transition"
          >
            <FileSpreadsheet className="w-4 h-4" />
            Export Excel (.xlsx)
          </button>
          <button
            onClick={handleExportPdf}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] text-xs font-semibold text-white transition"
          >
            <FileText className="w-4 h-4 text-emerald-300" />
            Export PDF (.pdf)
          </button>
        </div>
      </div>

      <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-sm text-left">
            <thead className="bg-slate-50 border-b border-slate-200 text-[11px] uppercase tracking-wider text-slate-500">
              <tr>
                <th className="px-4 py-3.5">Student ID</th>
                <th className="px-4 py-3.5">Name</th>
                <th className="px-3 py-3.5 text-center">Quiz ({plan?.quiz ?? 15})</th>
                <th className="px-3 py-3.5 text-center">Asgn ({plan?.assignment ?? 5})</th>
                <th className="px-3 py-3.5 text-center">Mid ({plan?.midterm ?? 25})</th>
                <th className="px-3 py-3.5 text-center">Final ({plan?.finalExam ?? 40})</th>
                <th className="px-3 py-3.5 text-center">Pres ({plan?.presentation ?? 8})</th>
                <th className="px-3 py-3.5 text-center">Att ({plan?.attendance ?? 7})</th>
                <th className="px-3 py-3.5 text-center">Total (100)</th>
                <th className="px-3 py-3.5 text-center">Grade</th>
                <th className="px-4 py-3.5">Remarks</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map((m) => (
                <tr key={m.id} className="hover:bg-slate-50/70">
                  <td className="px-4 py-3 font-mono text-xs font-semibold text-slate-700">{m.student?.studentId}</td>
                  <td className="px-4 py-3 font-medium text-slate-900">{m.student?.fullName}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.quiz}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.assignment}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.midterm}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.finalExam}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.presentation}</td>
                  <td className="px-3 py-3 text-center text-slate-700">{m.attendance}</td>
                  <td className="px-3 py-3 text-center font-bold text-slate-900">{m.totalMarks}</td>
                  <td className="px-3 py-3 text-center">
                    <span className="inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold bg-emerald-50 text-emerald-800 border border-emerald-200">
                      {m.letterGrade} ({m.gradePoint})
                    </span>
                  </td>
                  <td className="px-4 py-3 text-xs text-slate-500">{m.remarks || '—'}</td>
                </tr>
              ))}
              {filtered.length === 0 && (
                <tr>
                  <td colSpan={11} className="px-4 py-8 text-center text-xs text-slate-400">
                    No student marksheets match your search.
                  </td>
                </tr>
              )}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
