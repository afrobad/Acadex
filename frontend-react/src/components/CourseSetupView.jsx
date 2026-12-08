import React, { useEffect, useState } from 'react';
import { AlertCircle, CheckCircle2, RotateCcw, Save, Sliders } from 'lucide-react';
import { api } from '../api/client';

const DEFAULT_PLAN = {
  quiz: 15,
  assignment: 5,
  midterm: 25,
  finalExam: 40,
  presentation: 8,
  attendance: 7,
};

const FIELDS = [
  { key: 'quiz', label: 'Quiz', desc: 'Class quizzes / best-of assessments' },
  { key: 'assignment', label: 'Assignment', desc: 'Lab / homework / SRS artifacts' },
  { key: 'midterm', label: 'Midterm', desc: 'Mid-semester examination' },
  { key: 'finalExam', label: 'Final-Term', desc: 'Final semester examination' },
  { key: 'presentation', label: 'Presentation', desc: 'Project defense / viva presentation' },
  { key: 'attendance', label: 'Attendance', desc: 'Class participation & attendance' },
];

export default function CourseSetupView({ courseCode, course, notify, onMutated }) {
  const [plan, setPlan] = useState(DEFAULT_PLAN);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    if (!courseCode) return;
    setError('');
    api
      .getCoursePlan(courseCode)
      .then((data) => {
        setPlan({
          quiz: Number(data.quiz ?? 15),
          assignment: Number(data.assignment ?? 5),
          midterm: Number(data.midterm ?? 25),
          finalExam: Number(data.finalExam ?? 40),
          presentation: Number(data.presentation ?? 8),
          attendance: Number(data.attendance ?? 7),
        });
      })
      .catch((e) => setError(e.message));
  }, [courseCode]);

  const totalWeight = Number(
    (
      Number(plan.quiz || 0) +
      Number(plan.assignment || 0) +
      Number(plan.midterm || 0) +
      Number(plan.finalExam || 0) +
      Number(plan.presentation || 0) +
      Number(plan.attendance || 0)
    ).toFixed(2)
  );
  const isValidSum = totalWeight === 100;

  const handleSave = async (e) => {
    e.preventDefault();
    setError('');
    if (!isValidSum) {
      setError(`Total Plan Weight is ${totalWeight} marks. Weights must sum to exactly 100.`);
      return;
    }
    setSaving(true);
    try {
      await api.saveCoursePlan(courseCode, {
        quiz: Number(plan.quiz),
        assignment: Number(plan.assignment),
        midterm: Number(plan.midterm),
        finalExam: Number(plan.finalExam),
        presentation: Number(plan.presentation),
        attendance: Number(plan.attendance),
      });
      onMutated?.();
      notify(`Saved assessment plan for ${courseCode}`);
    } catch (err) {
      setError(err.message);
      notify(err.message, 'error');
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="max-w-4xl space-y-5">
      <div className="bg-white border border-slate-200 rounded-2xl p-6 shadow-sm">
        <div className="flex flex-wrap items-center justify-between gap-3 pb-4 border-b border-slate-100">
          <div>
            <h2 className="text-lg font-bold text-slate-900 flex items-center gap-2">
              <Sliders className="w-5 h-5 text-emerald-700" />
              Course Assessment Setup — {courseCode}
            </h2>
            <p className="text-xs text-slate-500 mt-0.5">
              {course?.title || 'Configure the 6 assessment category maximum marks (must sum to 100)'}
            </p>
          </div>
          <button
            type="button"
            onClick={() => setPlan(DEFAULT_PLAN)}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-xl border border-slate-200 hover:bg-slate-50 text-xs font-medium text-slate-700"
          >
            <RotateCcw className="w-3.5 h-3.5" />
            Reset DIU Default (15/5/25/40/8/7)
          </button>
        </div>

        <form onSubmit={handleSave} className="mt-5 space-y-5">
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
            {FIELDS.map((f) => (
              <div key={f.key} className="p-4 rounded-xl border border-slate-200 bg-slate-50/60">
                <label className="block text-xs font-bold text-slate-700 uppercase tracking-wide">
                  {f.label}
                </label>
                <p className="text-[11px] text-slate-500 mb-2">{f.desc}</p>
                <div className="flex items-center gap-2">
                  <input
                    type="number"
                    min="0"
                    max="100"
                    step="0.5"
                    value={plan[f.key]}
                    onChange={(e) => setPlan({ ...plan, [f.key]: e.target.value })}
                    className="w-full px-3 py-2 text-sm font-semibold rounded-xl border border-slate-200 bg-white focus:outline-none focus:ring-2 focus:ring-emerald-500/30 focus:border-emerald-600"
                  />
                  <span className="text-xs font-medium text-slate-400">marks</span>
                </div>
              </div>
            ))}
          </div>

          <div
            className={`p-4 rounded-xl border flex items-center justify-between gap-3 ${
              isValidSum
                ? 'bg-emerald-50 border-emerald-200 text-emerald-900'
                : 'bg-rose-50 border-rose-200 text-rose-900'
            }`}
          >
            <div className="flex items-center gap-2.5 text-sm font-semibold">
              {isValidSum ? (
                <CheckCircle2 className="w-5 h-5 text-emerald-600 shrink-0" />
              ) : (
                <AlertCircle className="w-5 h-5 text-rose-600 shrink-0" />
              )}
              <span>
                Total Plan Weight: {totalWeight} marks.{' '}
                {isValidSum ? 'Plan correctly sums to 100.' : 'Plan must sum to exactly 100 marks before saving.'}
              </span>
            </div>
            <button
              type="submit"
              disabled={saving || !isValidSum}
              className="inline-flex items-center gap-1.5 px-4 py-2 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-40 text-white text-xs font-semibold transition"
            >
              <Save className="w-3.5 h-3.5" />
              {saving ? 'Saving...' : 'Save Plan'}
            </button>
          </div>

          {error && (
            <div className="p-3 rounded-xl bg-rose-50 border border-rose-200 text-xs font-medium text-rose-700">
              {error}
            </div>
          )}
        </form>
      </div>
    </div>
  );
}
