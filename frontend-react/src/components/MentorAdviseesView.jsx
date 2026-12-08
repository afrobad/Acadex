import React, { useEffect, useState } from 'react';
import { AlertTriangle, CheckCircle2, Users } from 'lucide-react';
import { api } from '../api/client';
import { EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

export default function MentorAdviseesView() {
  const [data, setData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  useEffect(() => {
    api
      .getMentorAdvisees()
      .then(setData)
      .catch((e) => setError(e.message))
      .finally(() => setLoading(false));
  }, []);

  if (loading) return <LoadingState message="Loading assigned advisees..." />;
  if (error) return <ErrorBanner message={error} />;
  if (!data || !data.advisees || data.advisees.length === 0) {
    return (
      <EmptyState
        title="No advisees assigned"
        message="You have no assigned advisees in mentor_assignments."
      />
    );
  }

  return (
    <div className="space-y-6">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2 text-xs font-bold text-teal-700 uppercase tracking-wider">
            <Users className="w-4 h-4" />
            Academic Mentor Advisee Tracker
          </div>
          <h2 className="text-xl font-bold text-slate-900 mt-1">
            Assigned Advisees for {data.mentorName}
          </h2>
          <p className="text-xs text-slate-500">
            Scoped strictly to students assigned to your mentor profile across current courses.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <div className="px-4 py-2 rounded-xl bg-slate-50 border border-slate-200 text-xs font-semibold">
            Total Advisees: <span className="font-bold text-slate-900">{data.adviseeCount}</span>
          </div>
          <div className="px-4 py-2 rounded-xl bg-rose-50 border border-rose-200 text-xs font-semibold text-rose-800">
            At Risk: <span className="font-bold">{data.atRiskAdviseesCount}</span>
          </div>
        </div>
      </div>

      <div className="space-y-4">
        {data.advisees.map((adv) => (
          <div
            key={adv.studentId}
            className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm space-y-3"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h3 className="text-base font-bold text-slate-900">
                  {adv.fullName} <span className="text-slate-500 font-mono text-xs">({adv.studentRegId})</span>
                </h3>
                <p className="text-xs text-slate-500">
                  {adv.email} · {adv.batch} Sec {adv.section}
                  {adv.advisorNotes ? ` · Note: ${adv.advisorNotes}` : ''}
                </p>
              </div>
              <span
                className={`inline-flex items-center gap-1 px-3 py-1 rounded-full text-xs font-bold ${
                  adv.overallStatus === 'AT_RISK'
                    ? 'bg-rose-50 text-rose-700 border border-rose-200'
                    : 'bg-emerald-50 text-emerald-700 border border-emerald-200'
                }`}
              >
                {adv.overallStatus === 'AT_RISK' ? (
                  <AlertTriangle className="w-3.5 h-3.5" />
                ) : (
                  <CheckCircle2 className="w-3.5 h-3.5" />
                )}
                {adv.overallStatus}
              </span>
            </div>

            <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
              {adv.courses.map((c, idx) => (
                <div key={idx} className="p-3.5 rounded-xl bg-slate-50 border border-slate-200 text-xs space-y-1">
                  <div className="flex items-center justify-between font-bold text-slate-800">
                    <span>
                      {c.courseCode} — {c.courseTitle}
                    </span>
                    <span className="text-teal-800">Rank {c.rankDisplay}</span>
                  </div>
                  <div className="flex items-center justify-between text-slate-600">
                    <span>
                      Pre-Final: {c.preFinalPercentage != null ? `${c.preFinalPercentage}% (${c.estimatedLetterGrade})` : 'N/A'}
                    </span>
                    <span>
                      Attendance: {c.attendancePercentage != null ? `${c.attendancePercentage}%` : 'N/A'}
                    </span>
                  </div>
                  {c.riskFlags?.length > 0 && (
                    <div className="text-rose-700 font-semibold pt-1">
                      Flags: {c.riskFlags.join(', ')}
                    </div>
                  )}
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
