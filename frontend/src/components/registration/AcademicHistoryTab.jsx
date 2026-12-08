import { Layers } from 'lucide-react';

export default function AcademicHistoryTab({ courses, history, enrollment, term }) {
    const byCode = Object.fromEntries(courses.map((c) => [c.courseCode, c]));

    // One row per completed course (latest completed attempt).
    const completedMap = new Map();
    history
        .filter((h) => h.status === 'COMPLETED')
        .forEach((h) => completedMap.set(h.courseCode, h));
    const completed = [...completedMap.values()];

    const failed = courses.filter((c) => c.status === 'FAILED');
    const incomplete = courses.filter((c) => c.status === 'INCOMPLETE');
    const enrolled = enrollment.courseCodes.map((code) => byCode[code]).filter(Boolean);

    return (
        <div className="p-6 space-y-6">
            <div className="bg-[#111622] border border-blue-500/30 rounded-xl p-5 space-y-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                        <Layers className="w-4 h-4 text-blue-400" />
                        <h4 className="text-sm font-semibold text-white">
                            Currently Enrolled Courses — {term} (Registered by Faculty)
                        </h4>
                    </div>
                    {enrolled.length > 0 && enrollment.section && (
                        <span className="text-xs px-2.5 py-1 rounded-md bg-blue-500/15 text-blue-300 border border-blue-500/30">
                            Section: {enrollment.section} · Lab: {enrollment.labSection || 'N/A'}
                        </span>
                    )}
                </div>

                {enrolled.length === 0 ? (
                    <p className="text-xs text-slate-400">
                        No courses confirmed yet for {term}. Add courses in the Course Offered tab and click
                        &ldquo;Confirm &amp; Save Enrollment&rdquo;.
                    </p>
                ) : (
                    <div className="grid grid-cols-1 md:grid-cols-2 gap-3 pt-1">
                        {enrolled.map((course) => (
                            <div
                                key={course.courseCode}
                                className="bg-[#161B26] border border-[#262E3F] rounded-lg p-3.5 flex items-center justify-between gap-3"
                            >
                                <div>
                                    <p className="text-sm font-semibold text-white">
                                        {course.courseCode} · {course.courseName}
                                    </p>
                                    <p className="text-xs text-slate-400 mt-0.5">
                                        {Number(course.credits).toFixed(1)} Credits ·{' '}
                                        {course.status === 'FAILED' ? 'Retake Enrollment' : 'Regular Enrollment'}
                                    </p>
                                </div>
                                <span className="px-2.5 py-1 rounded-full text-[11px] font-semibold bg-blue-500/20 text-blue-300 border border-blue-500/30 shrink-0">
                                    Enrolled (In Progress)
                                </span>
                            </div>
                        ))}
                    </div>
                )}
            </div>

            <div className="grid grid-cols-1 lg:grid-cols-3 gap-4">
                <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4 space-y-3">
                    <h4 className="text-xs font-semibold uppercase tracking-wider text-[#4ade80]">
                        Completed Courses ({completed.length})
                    </h4>
                    {completed.length === 0 ? (
                        <p className="text-xs text-slate-400">No completed courses on record.</p>
                    ) : (
                        <div className="space-y-2">
                            {completed.map((h) => (
                                <div
                                    key={h.courseCode}
                                    className="px-3 py-2 rounded-lg bg-[#161B26] border border-[#262E3F] flex items-center justify-between text-xs"
                                >
                                    <span className="text-slate-200 font-medium">
                                        {h.courseCode} · {h.courseName}
                                    </span>
                                    <span className="text-emerald-400 shrink-0 ml-2">
                                        {h.letterGrade ? `${h.letterGrade} · ` : ''}Completed
                                    </span>
                                </div>
                            ))}
                        </div>
                    )}
                </div>

                <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4 space-y-3">
                    <h4 className="text-xs font-semibold uppercase tracking-wider text-[#f87171]">
                        Failed Courses ({failed.length})
                    </h4>
                    {failed.length === 0 ? (
                        <p className="text-xs text-slate-400">No failed courses on record.</p>
                    ) : (
                        <div className="space-y-2">
                            {failed.map((course) => (
                                <div
                                    key={course.courseCode}
                                    className="px-3 py-2 rounded-lg bg-red-500/10 border border-red-500/30 flex items-center justify-between gap-2 text-xs"
                                >
                                    <span className="text-red-200 font-medium">
                                        {course.courseCode} · {course.courseName}
                                    </span>
                                    <span className="px-2 py-0.5 rounded bg-red-500/20 text-red-300 text-[10px] shrink-0">
                                        {course.mandatoryRetake ? 'Mandatory Retake' : 'Optional Retake'}
                                    </span>
                                </div>
                            ))}
                        </div>
                    )}
                </div>

                <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4 space-y-3">
                    <h4 className="text-xs font-semibold uppercase tracking-wider text-amber-300">
                        Incomplete (I) Courses ({incomplete.length})
                    </h4>
                    {incomplete.length === 0 ? (
                        <p className="text-xs text-slate-400">No incomplete courses on record.</p>
                    ) : (
                        <div className="space-y-2">
                            {incomplete.map((course) => (
                                <div
                                    key={course.courseCode}
                                    className="px-3 py-2 rounded-lg bg-amber-500/10 border border-amber-500/30 flex items-center justify-between gap-2 text-xs"
                                >
                                    <span className="text-amber-200 font-medium">
                                        {course.courseCode} · {course.courseName}
                                    </span>
                                    <span className="px-2 py-0.5 rounded bg-amber-500/20 text-amber-300 text-[10px] shrink-0">
                                        Incomplete
                                    </span>
                                </div>
                            ))}
                        </div>
                    )}
                </div>
            </div>
        </div>
    );
}
