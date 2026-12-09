import { useEffect, useMemo, useRef, useState } from 'react';
import { Plus, X, Check, Clock3, ChevronDown, RotateCcw, Search, Wand2 } from 'lucide-react';

const FILTERS = [
    { id: 'ALL', label: 'All Dept Courses' },
    { id: 'ELIGIBLE_ADD', label: 'Available to Add' },
    { id: 'FAILED', label: 'Failed (Retake)' },
    { id: 'NOT_COMPLETED', label: 'Not Completed' },
    { id: 'COMPLETED', label: 'Completed' }
];

const SECTION_CAP = 50;
const LAB_CAP = 25;

function SeatMeter({ label, filled, capacity }) {
    const left = Math.max(0, capacity - filled);
    const pct = Math.min(100, (filled / capacity) * 100);
    const color = left === 0 ? 'bg-[#f87171]' : left <= capacity * 0.15 ? 'bg-amber-400' : 'bg-[#22c55e]';
    return (
        <div className="mt-2">
            <div className="flex items-center justify-between text-[11px]">
                <span className="text-slate-400">{label}</span>
                <span className={left === 0 ? 'text-[#f87171] font-semibold' : 'text-slate-300'}>
                    {left === 0 ? 'Full' : `${left} slot${left === 1 ? '' : 's'} available`} · {filled}/{capacity}
                </span>
            </div>
            <div className="mt-1 h-1.5 rounded-full bg-[#161B26] border border-[#262E3F] overflow-hidden">
                <div className={`h-full ${color}`} style={{ width: `${pct}%` }} />
            </div>
        </div>
    );
}

function sectionOptions(batch) {
    const digits = String(batch || '').match(/\d+/);
    const prefix = digits ? digits[0] : '42';
    return 'ABCDEFGHIJ'.split('').map((l) => `${prefix}_${l}`);
}

export default function CourseEnrollmentPanel({
    student, courses, staged, stagedCodes, confirmedCodes, stagedCredits,
    section, labSection, setSection, setLabSection, saving,
    sectionSlots = [], labSlots = [], savedSection, savedLab,
    onAdd, onRemove, onAutomate, onClear, onConfirm
}) {
    const [open, setOpen] = useState(false);
    const [query, setQuery] = useState('');
    const [filter, setFilter] = useState('ALL');
    const ref = useRef(null);

    useEffect(() => {
        const handler = (e) => {
            if (ref.current && !ref.current.contains(e.target)) setOpen(false);
        };
        document.addEventListener('mousedown', handler);
        return () => document.removeEventListener('mousedown', handler);
    }, []);

    const filtered = useMemo(() => {
        const q = query.toLowerCase();
        return courses.filter((c) => {
            if (!c.courseCode.toLowerCase().includes(q) && !c.courseName.toLowerCase().includes(q)) {
                return false;
            }
            if (filter === 'ELIGIBLE_ADD') return c.canAdd && !stagedCodes.includes(c.courseCode);
            if (filter === 'FAILED') return c.status === 'FAILED';
            if (filter === 'NOT_COMPLETED') return c.status !== 'COMPLETED' && c.status !== 'FAILED';
            if (filter === 'COMPLETED') return c.status === 'COMPLETED';
            return true;
        });
    }, [courses, query, filter, stagedCodes]);

    const sections = sectionOptions(student.batch);
    const secInfo = (name) => sectionSlots.find((x) => x.name === name);
    const labInfo = (sec, name) => labSlots.find((x) => x.section === sec && x.name === name);
    const secFilled = (name) => (secInfo(name) ? secInfo(name).filled : 0);
    const labFilled = (name) => (labInfo(section, name) ? labInfo(section, name).filled : 0);
    const labs = useMemo(() => {
        if (!section) return [];
        const letter = section.split('_')[1];
        return letter ? [`${letter}1`, `${letter}2`] : [];
    }, [section]);

    return (
        <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-5 space-y-5">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3 border-b border-[#262E3F] pb-4">
                <div>
                    <h4 className="text-base font-semibold text-white">Course Enrollment</h4>
                    <div className="flex items-center gap-2 mt-1 text-xs">
                        <span className="px-2 py-0.5 rounded bg-blue-500/15 text-blue-300 font-medium">
                            {staged.length} Courses Added
                        </span>
                        <span className="text-slate-500">·</span>
                        <span className="text-slate-300 font-medium">
                            {stagedCredits.toFixed(1)} Credits
                        </span>
                    </div>
                </div>

                <div className="flex items-center gap-2 flex-wrap">
                    <button
                        type="button"
                        onClick={onAutomate}
                        title="Automatically add all eligible regular courses and mandatory retakes"
                        className="inline-flex items-center gap-1.5 bg-[#1b2436] hover:bg-[#243047] text-[#ADFA1D] border border-[#ADFA1D]/30 text-xs font-semibold px-3.5 py-2.5 rounded-lg transition-all"
                    >
                        <Wand2 className="w-3.5 h-3.5" />
                        <span>Automate</span>
                    </button>

                    <div className="relative" ref={ref}>
                        <button
                            type="button"
                            onClick={() => setOpen((p) => !p)}
                            className="inline-flex items-center gap-1.5 bg-[#2563EB] hover:bg-blue-500 text-white text-xs font-semibold px-3.5 py-2.5 rounded-lg shadow-sm transition-all"
                        >
                            <Plus className="w-3.5 h-3.5" />
                            <span>Add Course</span>
                            <ChevronDown className={`w-3.5 h-3.5 transition-transform ${open ? 'rotate-180' : ''}`} />
                        </button>

                        {open && (
                            <div className="absolute right-0 mt-2 w-[90vw] sm:w-[540px] bg-[#161B26] border border-[#323d52] rounded-xl shadow-2xl z-40 overflow-hidden">
                                <div className="p-3.5 bg-[#0f131c] border-b border-[#262E3F] space-y-2.5">
                                    <div className="flex items-center justify-between">
                                        <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-300">
                                            Department Course Catalog ({student.department})
                                        </span>
                                        <button
                                            type="button"
                                            onClick={() => setOpen(false)}
                                            className="text-slate-400 hover:text-white p-1"
                                        >
                                            <X className="w-4 h-4" />
                                        </button>
                                    </div>

                                    <div className="relative">
                                        <Search className="w-3.5 h-3.5 text-slate-400 absolute left-3 top-1/2 -translate-y-1/2" />
                                        <input
                                            type="text"
                                            value={query}
                                            onChange={(e) => setQuery(e.target.value)}
                                            placeholder="Search course code or title..."
                                            className="w-full bg-[#161B26] border border-[#2a3447] rounded-lg pl-9 pr-3 py-1.5 text-xs text-white placeholder-slate-400 focus:outline-none focus:border-blue-500"
                                        />
                                    </div>

                                    <div className="flex flex-wrap gap-1.5">
                                        {FILTERS.map((pill) => (
                                            <button
                                                key={pill.id}
                                                type="button"
                                                onClick={() => setFilter(pill.id)}
                                                className={`px-2.5 py-1 rounded-md text-[11px] font-medium transition-colors ${
                                                    filter === pill.id
                                                        ? 'bg-[#2563EB] text-white'
                                                        : 'bg-[#1c2333] text-slate-300 hover:bg-[#252e42]'
                                                }`}
                                            >
                                                {pill.label}
                                            </button>
                                        ))}
                                    </div>
                                </div>

                                <div className="max-h-80 overflow-y-auto divide-y divide-[#222938]">
                                    {filtered.length === 0 ? (
                                        <div className="p-6 text-center text-xs text-slate-400">
                                            No department courses match your filter.
                                        </div>
                                    ) : (
                                        filtered.map((course) => {
                                            const isStaged = stagedCodes.includes(course.courseCode);
                                            const isConfirmed = confirmedCodes.includes(course.courseCode)
                                                && Boolean(savedSection && savedLab);
                                            const completed = course.status === 'COMPLETED';
                                            const failed = course.status === 'FAILED';
                                            const optionalRetake = failed && !course.mandatoryRetake;
                                            const prereqsMet = course.missingPrerequisites.length === 0;

                                            return (
                                                <div
                                                    key={course.courseCode}
                                                    className="p-3.5 hover:bg-[#1c2230] transition-colors flex flex-col sm:flex-row sm:items-center justify-between gap-3"
                                                >
                                                    <div className="space-y-1.5 flex-1">
                                                        <div className="flex flex-wrap items-center gap-2">
                                                            <span className="text-xs font-semibold text-white">
                                                                {course.courseCode} · {course.courseName}
                                                            </span>
                                                            {!course.regularOffering && (
                                                                <span className="text-[10px] px-2 py-0.5 rounded bg-slate-700/70 text-slate-300">
                                                                    Outside Regular Sem
                                                                </span>
                                                            )}
                                                        </div>

                                                        <div className="flex flex-wrap items-center gap-1.5 text-[11px]">
                                                            {completed && (
                                                                <span className="px-2 py-0.5 rounded-full font-medium bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                                                                    Completed
                                                                </span>
                                                            )}
                                                            {failed && (
                                                                <span className="px-2 py-0.5 rounded-full font-medium bg-red-500/15 text-red-400 border border-red-500/30">
                                                                    Failed
                                                                </span>
                                                            )}
                                                            {!completed && !failed && (
                                                                <span className="px-2 py-0.5 rounded-full font-medium bg-amber-500/15 text-amber-300 border border-amber-500/30">
                                                                    Not Completed
                                                                </span>
                                                            )}
                                                            {course.mandatoryRetake && (
                                                                <span className="px-2 py-0.5 rounded-full font-semibold bg-rose-600/25 text-rose-300 border border-rose-500/40">
                                                                    Mandatory Retake
                                                                </span>
                                                            )}
                                                            {optionalRetake && (
                                                                <span className="px-2 py-0.5 rounded-full font-medium bg-purple-500/20 text-purple-300 border border-purple-500/30">
                                                                    Optional Retake
                                                                </span>
                                                            )}
                                                        </div>

                                                        <div className="text-[11px] flex flex-wrap items-center gap-1.5">
                                                            <span className="text-slate-400">
                                                                Prerequisites:{' '}
                                                                <span className="text-slate-200">
                                                                    {course.prerequisites.length > 0
                                                                        ? course.prerequisites.join(', ')
                                                                        : 'None'}
                                                                </span>
                                                            </span>
                                                            {course.prerequisites.length > 0 && (
                                                                <>
                                                                    <span className="text-slate-600">•</span>
                                                                    {prereqsMet ? (
                                                                        <span className="text-[#4ade80] font-medium">
                                                                            Prerequisites Completed
                                                                        </span>
                                                                    ) : (
                                                                        <span className="text-[#f87171] font-medium">
                                                                            Missing: {course.missingPrerequisites.join(', ')}
                                                                        </span>
                                                                    )}
                                                                </>
                                                            )}
                                                        </div>
                                                    </div>

                                                    <div className="shrink-0 self-end sm:self-center">
                                                        {isStaged && isConfirmed ? (
                                                            <span className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-medium bg-[#192b22] text-[#4ade80] border border-[#4ade80]/30">
                                                                <Check className="w-3.5 h-3.5" />
                                                                Enrolled
                                                            </span>
                                                        ) : isStaged ? (
                                                            <span className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-medium bg-amber-500/15 text-amber-300 border border-amber-500/30">
                                                                <Clock3 className="w-3.5 h-3.5" />
                                                                Pending
                                                            </span>
                                                        ) : course.canAdd ? (
                                                            <button
                                                                type="button"
                                                                onClick={() => onAdd(course)}
                                                                className="inline-flex items-center gap-1 px-3 py-1.5 rounded-lg text-xs font-medium bg-[#2563EB] hover:bg-blue-500 text-white transition-colors"
                                                            >
                                                                <Plus className="w-3.5 h-3.5" />
                                                                Add
                                                            </button>
                                                        ) : (
                                                            <button
                                                                type="button"
                                                                disabled
                                                                className="px-3 py-1.5 rounded-lg text-xs font-medium bg-[#1f2636] text-slate-500 border border-[#2a3347] cursor-not-allowed"
                                                            >
                                                                {completed ? 'Completed' : 'Locked'}
                                                            </button>
                                                        )}
                                                    </div>
                                                </div>
                                            );
                                        })
                                    )}
                                </div>
                            </div>
                        )}
                    </div>
                </div>
            </div>

            {staged.length === 0 ? (
                <div className="py-10 px-4 text-center border border-dashed border-[#2a3447] rounded-xl space-y-2">
                    <p className="text-sm font-medium text-slate-300">No courses added yet</p>
                    <p className="text-xs text-slate-400 max-w-sm mx-auto">
                        Click <span className="text-[#ADFA1D] font-medium">Automate</span> to populate eligible
                        &amp; mandatory retake courses, use{' '}
                        <span className="text-blue-400 font-medium">+ Add Course</span>, or click{' '}
                        <span className="text-blue-400 font-medium">+ Add</span> on the left panel.
                    </p>
                </div>
            ) : (
                <div className="space-y-2.5">
                    {staged.map((course) => {
                        const isConfirmed = confirmedCodes.includes(course.courseCode)
                            && Boolean(savedSection && savedLab);
                        const failed = course.status === 'FAILED';
                        return (
                            <div
                                key={course.courseCode}
                                className={`flex items-center justify-between gap-3 p-3.5 rounded-xl border transition-all ${
                                    course.mandatoryRetake
                                        ? 'bg-[#1f171c] border-rose-500/40'
                                        : 'bg-[#161B26] border-[#262E3F]'
                                }`}
                            >
                                <div className="min-w-0">
                                    <p className="text-sm font-semibold text-white truncate">
                                        {course.courseCode} · {course.courseName}
                                    </p>
                                    <div className="flex flex-wrap items-center gap-2 mt-1.5">
                                        <span className="text-[11px] text-slate-400">
                                            {Number(course.credits).toFixed(1)} Credits
                                        </span>
                                        {course.mandatoryRetake && (
                                            <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-rose-500/20 text-rose-300 border border-rose-500/40">
                                                Mandatory Retake
                                            </span>
                                        )}
                                        {failed && !course.mandatoryRetake && (
                                            <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-purple-500/20 text-purple-300 border border-purple-500/30">
                                                Optional Retake
                                            </span>
                                        )}
                                        {!failed && (
                                            <span className="px-2 py-0.5 rounded-full text-[10px] font-medium bg-blue-500/15 text-blue-300">
                                                {course.regularOffering ? 'Regular' : 'Dept Elective'}
                                            </span>
                                        )}
                                        {isConfirmed ? (
                                            <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-emerald-500/20 text-emerald-300">
                                                Enrolled
                                            </span>
                                        ) : (
                                            <span className="px-2 py-0.5 rounded-full text-[10px] font-semibold bg-amber-500/20 text-amber-300">
                                                Pending
                                            </span>
                                        )}
                                    </div>
                                </div>

                                <button
                                    type="button"
                                    onClick={() => onRemove(course)}
                                    title={`Remove ${course.courseCode} from Course Enrollment`}
                                    className="p-2 rounded-lg bg-[#0B0F17] hover:bg-red-500/20 border border-[#262E3F] hover:border-red-500/40 text-slate-300 hover:text-red-400 transition-colors shrink-0"
                                >
                                    <X className="w-4 h-4" />
                                </button>
                            </div>
                        );
                    })}
                </div>
            )}

            <div className="pt-2 border-t border-[#262E3F] space-y-3">
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
                    <div>
                        <label className="block text-xs font-medium text-slate-300 mb-1.5">Section</label>
                        <div className="relative">
                            <select
                                value={section}
                                onChange={(e) => {
                                    setSection(e.target.value);
                                    setLabSection('');
                                }}
                                className="w-full appearance-none bg-[#161B26] border border-[#2a3447] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#2563EB]"
                            >
                                <option value="">
                                    Select Section ({sections[0]} - {sections[sections.length - 1]})
                                </option>
                                {sections.map((sec) => {
                                    const filled = secFilled(sec);
                                    const full = filled >= SECTION_CAP && sec !== savedSection;
                                    return (
                                        <option key={sec} value={sec} disabled={full}>
                                            {sec} — {filled}/{SECTION_CAP}
                                        </option>
                                    );
                                })}
                            </select>
                            <ChevronDown className="w-4 h-4 text-slate-400 absolute right-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                        </div>
                    </div>

                    {section && (
                        <div>
                            <label className="block text-xs font-medium text-slate-300 mb-1.5">
                                Lab Section ({section})
                            </label>
                            <div className="relative">
                                <select
                                    value={labSection}
                                    onChange={(e) => setLabSection(e.target.value)}
                                    className="w-full appearance-none bg-[#161B26] border border-[#2a3447] rounded-lg px-3.5 py-2.5 text-xs text-white focus:outline-none focus:border-[#2563EB]"
                                >
                                    <option value="">Select Lab ({labs.join(' / ')})</option>
                                    {labs.map((lab) => {
                                        const filled = labFilled(lab);
                                        const full = filled >= LAB_CAP
                                            && !(section === savedSection && lab === savedLab);
                                        return (
                                            <option key={lab} value={lab} disabled={full}>
                                                {lab} — {filled}/{LAB_CAP}
                                            </option>
                                        );
                                    })}
                                </select>
                                <ChevronDown className="w-4 h-4 text-slate-400 absolute right-3 top-1/2 -translate-y-1/2 pointer-events-none" />
                            </div>
                        </div>
                    )}
                </div>

                {section && (
                    <div className="bg-[#161B26] border border-[#262E3F] rounded-lg px-3.5 py-3">
                        <SeatMeter label={`Section ${section}`} filled={secFilled(section)} capacity={SECTION_CAP} />
                        {labSection && (
                            <SeatMeter label={`Lab ${labSection}`} filled={labFilled(labSection)} capacity={LAB_CAP} />
                        )}
                    </div>
                )}

                <div className="pt-2 flex flex-wrap items-center justify-between gap-3">
                    <button
                        type="button"
                        onClick={onClear}
                        className="inline-flex items-center gap-1.5 text-xs text-slate-400 hover:text-white transition-colors"
                    >
                        <RotateCcw className="w-3.5 h-3.5" />
                        Clear All
                    </button>

                    <button
                        type="button"
                        onClick={onConfirm}
                        disabled={saving}
                        className="bg-[#22c55e] hover:bg-emerald-500 disabled:opacity-60 text-slate-950 font-semibold text-xs sm:text-sm px-5 py-2.5 rounded-lg transition-colors shadow-sm"
                    >
                        {saving ? 'Saving…' : 'Confirm & Save Enrollment'}
                    </button>
                </div>
            </div>
        </div>
    );
}
