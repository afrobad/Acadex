import { useNavigate } from 'react-router-dom';
import { ArrowRight } from 'lucide-react';

const STATUS_LABEL = {
    ACTIVE: 'Active',
    INACTIVE: 'Inactive',
    DROPPED_OUT: 'Dropped out'
};

const STATUS_STYLE = {
    ACTIVE: 'bg-[#dcfce7] text-[#166534]',
    INACTIVE: 'bg-[#fef3c7] text-[#92400e]',
    DROPPED_OUT: 'bg-[#fee2e2] text-[#991b1b]'
};

export default function StudentOverview({ student, summary }) {
    const navigate = useNavigate();

    const initials = (student.fullName || '?')
        .split(' ')
        .map((w) => w[0])
        .slice(0, 2)
        .join('')
        .toUpperCase();

    const status = student.status || 'ACTIVE';
    const completed = Number(summary.creditsCompleted);
    const total = Number(summary.totalProgramCredits);

    return (
        <div className="bg-[#161B26] border border-[#262E3F] rounded-xl p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-5">
            <div className="flex items-center gap-4">
                <div className="w-12 h-12 rounded-full bg-[#dbeafe] text-[#1e3a8a] font-bold flex items-center justify-center text-sm shrink-0">
                    {initials}
                </div>
                <div>
                    <h2 className="text-lg font-semibold text-white leading-tight">
                        {student.fullName}
                    </h2>
                    <p className="text-xs text-slate-400 mt-1">
                        {student.studentId}
                        {student.department ? ` · ${student.department}` : ''}
                        {student.currentSemester ? ` · Semester ${student.currentSemester}` : ''}
                    </p>
                    <span
                        className={`inline-block mt-2 px-3 py-0.5 rounded-full text-xs font-medium ${
                            STATUS_STYLE[status] || STATUS_STYLE.ACTIVE
                        }`}
                    >
                        {STATUS_LABEL[status] || status}
                    </span>
                </div>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 lg:w-auto flex-1 max-w-2xl">
                <div className="bg-[#111622] border border-[#262E3F] rounded-xl px-4 py-3">
                    <p className="text-xs text-slate-400">CGPA</p>
                    <p className="text-2xl font-bold text-white mt-1">
                        {Number(summary.cgpa).toFixed(2)}/4
                    </p>
                </div>

                <div className="bg-[#111622] border border-[#262E3F] rounded-xl px-4 py-3">
                    <p className="text-xs text-slate-400">Completed credits</p>
                    <p className="text-2xl font-bold text-white mt-1">
                        {completed}{' '}
                        <span className="text-base font-medium text-slate-400">/ {total}</span>
                    </p>
                </div>

                <button
                    type="button"
                    onClick={() =>
                        navigate(`/performance?studentId=${encodeURIComponent(student.studentId)}`)
                    }
                    className="bg-[#111622] hover:bg-[#1c2333] border border-[#262E3F] rounded-xl px-4 py-3 flex items-center justify-center gap-2 text-sm font-medium text-slate-200 transition-colors"
                >
                    <span>View academic performance</span>
                    <ArrowRight className="w-4 h-4" />
                </button>
            </div>
        </div>
    );
}
