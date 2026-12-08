import React, { useEffect, useState } from 'react';
import { AlertTriangle, Award, TrendingUp } from 'lucide-react';
import { api } from '../api/client';
import { EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

export default function StudentProgressView() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api
      .getStudentMyProgress()
      .then(setData)
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <LoadingState message="Loading your academic progress..." />;
  if (error) return <ErrorBanner message={error} />;
  if (!data) return <EmptyState title="No progress data" message="No enrolled courses found." />;

  return (
    <div className="space-y-6">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm">
        <div className="flex items-center gap-2 text-xs font-bold text-emerald-700 uppercase tracking-wider">
          <TrendingUp className="w-4 h-4" />
          My Academic Progress &amp; Pre-Final Standing
        </div>
        <h2 className="text-xl font-bold text-slate-900 mt-1">
          {data.student?.fullName} ({data.student?.studentId})
        </h2>
        <p className="text-xs text-slate-500">
          Section-scoped pre-final standing, attendance health, and multi-semester GPA history.
        </p>
      </div>

      {data.alerts?.length > 0 && (
        <div className="bg-rose-50 border border-rose-200 rounded-2xl p-4 space-y-2">
          <div className="flex items-center gap-2 text-xs font-bold text-rose-800 uppercase">
            <AlertTriangle className="w-4 h-4" />
            Early Warning Notices ({data.alerts.length})
          </div>
          {data.alerts.map((a) => (
            <div key={a.id} className="text-xs text-rose-900 bg-white/80 rounded-xl p-3 border border-rose-100">
              <span className="font-bold">{a.courseCode}:</span> {a.message}
              {a.recommendedAction && <div className="text-slate-600 mt-1">Action: {a.recommendedAction}</div>}
            </div>
          ))}
        </div>
      )}

      <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
        {data.currentCourses.map((c, idx) => (
          <div key={idx} className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
            <div className="flex items-start justify-between gap-2">
              <div>
                <div className="text-xs font-bold text-teal-700">
                  {c.courseCode} · Sec {c.sectionName} ({c.semester})
                </div>
                <h3 className="text-base font-bold text-slate-900">{c.courseTitle}</h3>
              </div>
              <span className="px-3 py-1 rounded-xl bg-[#0b2926] text-emerald-300 text-xs font-bold">
                Position {c.rankDisplay} of {c.rankedCohortSize}
              </span>
            </div>

            <div className="grid grid-cols-2 gap-3 text-xs">
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200">
                <div className="text-slate-500">Pre-Final Standing</div>
                <div className="text-base font-bold text-slate-900 mt-0.5">
                  {c.preFinalPercentage != null
                    ? `${c.preFinalPercentage}% (${c.estimatedLetterGrade})`
                    : 'N/A'}
                </div>
                {c.finalPending && <div className="text-[11px] text-amber-700">Final-Term Pending</div>}
              </div>
              <div className="p-3 rounded-xl bg-slate-50 border border-slate-200">
                <div className="text-slate-500">Attendance</div>
                <div className="text-base font-bold text-slate-900 mt-0.5">
                  {c.attendancePercentage != null ? `${c.attendancePercentage}%` : 'N/A'}
                </div>
                <div className="text-[11px] text-slate-500">
                  {c.presentCount}/{c.totalClasses} classes present
                </div>
              </div>
            </div>
          </div>
        ))}
      </div>

      {data.semesterHistory?.length > 0 && (
        <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3">
          <div className="flex items-center gap-2 text-sm font-bold text-slate-900">
            <Award className="w-4 h-4 text-emerald-600" />
            Completed Semester History
          </div>
          <div className="divide-y divide-slate-100 text-xs">
            {data.semesterHistory.map((h, i) => (
              <div key={i} className="py-2 flex items-center justify-between">
                <span>
                  <span className="font-semibold">{h.semester}</span> — {h.courseCode} ({h.courseTitle})
                </span>
                <span className="font-bold text-slate-900">
                  {h.letterGrade} ({h.gradePoint})
                </span>
              </div>
            ))}
          </div>
        </div>
      )}
    </div>
  );
}
