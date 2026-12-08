import { Info } from 'lucide-react';

export default function CreditProgressTab({ summary, courses, enrollment, term }) {
    const completed = Number(summary.creditsCompleted);
    const total = Number(summary.totalProgramCredits);
    const remaining = Math.max(0, total - completed);
    const percent = total > 0 ? (completed / total) * 100 : 0;

    const enrolledCredits = enrollment.courseCodes
        .map((code) => courses.find((c) => c.courseCode === code))
        .filter(Boolean)
        .reduce((sum, c) => sum + Number(c.credits), 0);

    return (
        <div className="p-6 space-y-4">
            <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-5 space-y-4">
                <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2.5 text-sm text-slate-200">
                        <Info className="w-5 h-5 text-blue-400 shrink-0" />
                        <span>Degree Credit Requirement Breakdown</span>
                    </div>
                    <span className="text-xs font-semibold text-[#ADFA1D]">
                        {percent.toFixed(1)}% Completed
                    </span>
                </div>

                <div className="w-full h-3 bg-[#161B26] rounded-full overflow-hidden border border-[#262E3F]">
                    <div
                        className="h-full bg-gradient-to-r from-[#2563EB] to-[#ADFA1D] transition-all duration-500"
                        style={{ width: `${Math.min(100, percent)}%` }}
                    />
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3 pt-1">
                    <div className="bg-[#161B26] border border-[#262E3F] rounded-lg p-3.5">
                        <p className="text-xs text-slate-400">Completed Credits</p>
                        <p className="text-lg font-bold text-white mt-0.5">
                            {completed} / {total}
                        </p>
                    </div>

                    <div className="bg-[#161B26] border border-[#262E3F] rounded-lg p-3.5">
                        <p className="text-xs text-slate-400">{term} Enrolled Credits</p>
                        <p className="text-lg font-bold text-[#4ade80] mt-0.5">
                            {enrolledCredits.toFixed(1)} Credits
                        </p>
                    </div>

                    <div className="bg-[#161B26] border border-[#262E3F] rounded-lg p-3.5">
                        <p className="text-xs text-slate-400">Remaining Credits</p>
                        <p className="text-lg font-bold text-slate-200 mt-0.5">
                            {remaining.toFixed(1)} Credits
                        </p>
                    </div>
                </div>
            </div>
        </div>
    );
}
