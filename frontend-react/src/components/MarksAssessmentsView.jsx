import React, { useEffect, useState } from 'react';
import { BookOpen } from 'lucide-react';
import { api } from '../api/client';
import MarksEntryView from './MarksEntryView';

export default function MarksAssessmentsView({ courseCode, course, notify, onMutated }) {
  const [plan, setPlan] = useState(null);
  const [marksCount, setMarksCount] = useState(0);

  useEffect(() => {
    if (!courseCode) return;
    Promise.all([api.getCoursePlan(courseCode), api.getMarks(courseCode)])
      .then(([p, m]) => {
        setPlan(p);
        setMarksCount(m.length);
      })
      .catch(() => {});
  }, [courseCode]);

  const categories = [
    { label: 'Quiz', max: plan?.quiz ?? 15 },
    { label: 'Assignment', max: plan?.assignment ?? 5 },
    { label: 'Midterm', max: plan?.midterm ?? 25 },
    { label: 'Final-Term', max: plan?.finalExam ?? 40 },
    { label: 'Presentation', max: plan?.presentation ?? 8 },
    { label: 'Attendance', max: plan?.attendance ?? 7 },
  ];

  return (
    <div className="space-y-5">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <h2 className="text-lg font-bold text-slate-900 flex items-center gap-2">
              <BookOpen className="w-5 h-5 text-emerald-700" />
              Marks &amp; Assessments Overview — {courseCode}
            </h2>
            <p className="text-xs text-slate-500">
              {course?.title} • {marksCount} recorded student gradebook entries
            </p>
          </div>
          <span className="px-3 py-1 rounded-full bg-slate-100 text-xs font-semibold text-slate-700">
            Section {course?.section || 'B2'} • {course?.batch || 'Batch 42'}
          </span>
        </div>

        <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
          {categories.map((cat) => (
            <div key={cat.label} className="p-3.5 rounded-xl bg-slate-50 border border-slate-200">
              <div className="text-[11px] font-bold uppercase tracking-wider text-slate-500">{cat.label}</div>
              <div className="text-xl font-bold text-slate-900 mt-1">{cat.max}</div>
              <div className="text-[11px] text-emerald-700 font-medium">Max Weight</div>
            </div>
          ))}
        </div>
      </div>

      <MarksEntryView courseCode={courseCode} course={course} notify={notify} onMutated={onMutated} />
    </div>
  );
}
