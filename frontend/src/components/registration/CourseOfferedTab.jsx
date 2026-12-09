import { useEffect, useMemo, useState } from 'react';
import { Plus, Check } from 'lucide-react';

import { apiRequest } from '../../services/api';
import CourseEnrollmentPanel from './CourseEnrollmentPanel';

const YEAR = '2026';
const SEMESTER = 'Fall';
// Keep this profile's existing rows out of the draft; the database changes only after confirmation.
const EMPTY_DEFAULT_REGISTRATION_STUDENT_ID = '241-35-102';

function initialCourseCodes(studentId, confirmedCodes) {
    return studentId === EMPTY_DEFAULT_REGISTRATION_STUDENT_ID ? [] : confirmedCodes;
}

export default function CourseOfferedTab({ data, onSaved, toast }) {
    const { student, summary, courses, enrollment } = data;
    const sectionSlots = data.sectionSlots || [];
    const labSlots = data.labSlots || [];

    const confirmedCodes = enrollment.courseCodes;

    // Courses sitting in "Course Enrollment". Starts from what is already
    // registered in the database for this term.
    const [stagedCodes, setStagedCodes] = useState(
        initialCourseCodes(student.studentId, confirmedCodes)
    );
    const [pendingCodes, setPendingCodes] = useState([]);
    const [section, setSection] = useState('');
    const [labSection, setLabSection] = useState('');
    const [saving, setSaving] = useState(false);
    const [editingStudentId, setEditingStudentId] = useState(student.studentId);

    const term = summary.currentTerm;

    useEffect(() => {
        if (editingStudentId === student.studentId) return;
        setEditingStudentId(student.studentId);
        setStagedCodes(initialCourseCodes(student.studentId, confirmedCodes));
        setPendingCodes([]);
        setSection('');
        setLabSection('');
    }, [confirmedCodes, editingStudentId, student.studentId]);

    const confirmedCodesForView = confirmedCodes.filter(
        (code) => !pendingCodes.includes(code)
    );

    const regularCourses = useMemo(
        () => courses.filter((c) => c.regularOffering),
        [courses]
    );

    const staged = stagedCodes
        .map((code) => courses.find((c) => c.courseCode === code))
        .filter(Boolean);

    const eligibleCount = regularCourses.filter((c) => c.canAdd).length;
    const retakeCount = staged.filter((c) => c.status === 'FAILED').length;
    const stagedCredits = staged.reduce((sum, c) => sum + Number(c.credits), 0);

    function addCourse(course) {
        if (course.status === 'COMPLETED') {
            toast(`${course.courseCode} is already completed by this student.`, 'warning');
            return;
        }
        if (course.missingPrerequisites.length > 0) {
            toast(
                `Cannot add ${course.courseCode}: Student does not satisfy prerequisites (Missing: ${course.missingPrerequisites.join(', ')}).`,
                'warning'
            );
            return;
        }
        if (stagedCodes.includes(course.courseCode)) {
            toast(`${course.courseCode} is already in Course Enrollment.`, 'warning');
            return;
        }
        setStagedCodes((prev) => [...prev, course.courseCode]);
        setPendingCodes((prev) => [...prev, course.courseCode]);
        toast(`Added ${course.courseCode} to Course Enrollment (Pending confirmation).`);
    }

    function removeCourse(course) {
        setStagedCodes((prev) => prev.filter((code) => code !== course.courseCode));
        setPendingCodes((prev) => prev.filter((code) => code !== course.courseCode));
        toast(`Removed ${course.courseCode} from Course Enrollment.`);
    }

    function automate() {
        const targets = courses.filter(
            (c) => (c.regularOffering && c.canAdd) || c.mandatoryRetake
        );
        if (targets.length === 0) {
            toast('No eligible regular courses or mandatory retakes to automate.', 'warning');
            return;
        }
        const additions = targets
            .map((course) => course.courseCode)
            .filter((code) => !stagedCodes.includes(code));
        setStagedCodes((prev) =>
            Array.from(new Set([...prev, ...targets.map((c) => c.courseCode)]))
        );
        setPendingCodes((prev) => Array.from(new Set([...prev, ...additions])));
        toast(`Automated ${targets.length} course(s): Eligible regular courses & mandatory retakes added.`);
    }

    function clearAll() {
        setStagedCodes([]);
        setPendingCodes([]);
        setSection('');
        setLabSection('');
        toast('Cleared Course Enrollment list.');
    }

    async function confirm() {
        if (stagedCodes.length === 0) {
            toast('Please add at least one course to Course Enrollment first.', 'warning');
            return;
        }
        const missing = courses.filter(
            (c) => c.mandatoryRetake && !stagedCodes.includes(c.courseCode)
        );
        if (missing.length > 0) {
            toast(
                `Mandatory Retake required: Please add ${missing.map((c) => c.courseCode).join(', ')} before confirming enrollment.`,
                'warning'
            );
            return;
        }
        if (!section) {
            toast('Please select a Section (e.g., 42_A) before confirming enrollment.', 'warning');
            return;
        }
        if (!labSection) {
            toast('Please select a Lab Section before confirming enrollment.', 'warning');
            return;
        }

        const secSlot = sectionSlots.find((x) => x.name === section);
        if (secSlot && secSlot.filled >= secSlot.capacity && section !== enrollment.section) {
            toast(`Section ${section} is full (${secSlot.filled}/${secSlot.capacity}). Choose another section.`, 'warning');
            return;
        }
        const labSlot = labSlots.find((x) => x.section === section && x.name === labSection);
        if (labSlot && labSlot.filled >= labSlot.capacity
            && !(section === enrollment.section && labSection === enrollment.labSection)) {
            toast(`Lab ${labSection} of ${section} is full (${labSlot.filled}/${labSlot.capacity}). Choose another lab.`, 'warning');
            return;
        }

        setSaving(true);
        try {
            const updated = await apiRequest(
                `/faculty/course-registration/students/${encodeURIComponent(student.studentId)}/enrollment`,
                {
                    method: 'PUT',
                    body: JSON.stringify({
                        academicYear: YEAR,
                        semester: SEMESTER,
                        section,
                        labSection,
                        courseCodes: stagedCodes
                    })
                }
            );
            onSaved(updated);
            setPendingCodes([]);
            toast(
                `Enrollment confirmed & saved for ${term} (${stagedCodes.length} courses · Section ${section} / Lab ${labSection}).`
            );
        } catch (x) {
            toast(x.message || 'Could not save enrollment.', 'warning');
        } finally {
            setSaving(false);
        }
    }

    return (
        <div className="p-5 sm:p-6">
            <div className="grid grid-cols-1 lg:grid-cols-2 gap-6 items-start">
                {/* LEFT PANEL */}
                <div className="space-y-4">
                    <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-5 flex items-center justify-between">
                        <div>
                            <p className="text-xs text-slate-400">Current Registration Semester</p>
                            <h3 className="text-xl font-bold text-white mt-1">{term}</h3>
                        </div>
                        <span className="px-3.5 py-1.5 rounded-full text-xs font-medium bg-[#1e3a8a]/60 text-[#93c5fd] border border-blue-500/30">
                            Current Semester
                        </span>
                    </div>

                    <div className="grid grid-cols-3 gap-3.5">
                        <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4">
                            <p className="text-2xl font-bold text-white">
                                {eligibleCount}{' '}
                                <span className="text-sm font-normal text-slate-400">
                                    / {regularCourses.length}
                                </span>
                            </p>
                            <p className="text-xs text-slate-400 mt-1">Eligible</p>
                        </div>
                        <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4">
                            <p className="text-2xl font-bold text-white">{staged.length}</p>
                            <p className="text-xs text-slate-400 mt-1">Added</p>
                        </div>
                        <div className="bg-[#111622] border border-[#262E3F] rounded-xl p-4">
                            <p className="text-2xl font-bold text-white">{retakeCount}</p>
                            <p className="text-xs text-slate-400 mt-1">Retake</p>
                        </div>
                    </div>

                    <div className="space-y-3 pt-1">
                        <p className="text-xs text-slate-400">
                            Regular courses offered in {term}. Click{' '}
                            <strong className="text-slate-200">+ Add</strong> to stage an eligible course into
                            Course Enrollment.
                        </p>

                        {regularCourses.length === 0 && (
                            <p className="text-xs text-slate-400">
                                No courses are offered to this batch for {term}.
                            </p>
                        )}

                        {regularCourses.map((course) => {
                            const isStaged = stagedCodes.includes(course.courseCode);
                            const isConfirmed = confirmedCodesForView.includes(course.courseCode);
                            const isCompleted = course.status === 'COMPLETED';
                            const notEligible = course.missingPrerequisites.length > 0;

                            return (
                                <div
                                    key={course.courseCode}
                                    className={`bg-[#111622] border border-[#262E3F] border-l-4 ${
                                        notEligible ? 'border-l-[#f87171]' : 'border-l-[#22c55e]'
                                    } rounded-xl p-4 sm:p-5 flex items-start justify-between gap-4 transition-all`}
                                >
                                    <div className="space-y-1.5">
                                        <h4 className="text-base font-semibold text-white">
                                            {course.courseCode} · {course.courseName}
                                        </h4>
                                        <p className="text-xs text-slate-400">
                                            Prerequisites:{' '}
                                            {course.prerequisites.length > 0
                                                ? course.prerequisites.join(', ')
                                                : 'None'}
                                        </p>

                                        <div className="pt-0.5">
                                            {isCompleted ? (
                                                <span className="inline-block px-2.5 py-0.5 rounded-md text-[11px] font-semibold bg-emerald-500/15 text-emerald-400 border border-emerald-500/30">
                                                    Completed
                                                </span>
                                            ) : notEligible ? (
                                                <span className="inline-block px-2.5 py-0.5 rounded-md text-[11px] font-semibold bg-[#f5c2c7]/15 text-[#f87171] border border-[#f87171]/30">
                                                    Not Eligible
                                                </span>
                                            ) : (
                                                <span className="inline-block px-2.5 py-0.5 rounded-md text-[11px] font-semibold bg-[#dcfce7]/15 text-[#4ade80] border border-[#4ade80]/30">
                                                    Eligible
                                                </span>
                                            )}
                                        </div>

                                        {!isCompleted && notEligible ? (
                                            <div className="pt-0.5 space-y-0.5">
                                                <p className="text-xs font-medium text-[#f87171]">
                                                    Missing: {course.missingPrerequisites.join(', ')}
                                                </p>
                                                <p className="text-xs text-[#f87171]">
                                                    Student does not satisfy all prerequisites.
                                                </p>
                                            </div>
                                        ) : !isCompleted ? (
                                            <p className="text-xs font-medium text-[#4ade80] pt-0.5">
                                                All requirements satisfied.
                                            </p>
                                        ) : null}
                                    </div>

                                    <div className="shrink-0">
                                        {isCompleted ? (
                                            <span className="px-3.5 py-1.5 rounded-lg text-xs font-medium bg-[#1f2636] text-slate-500 border border-[#2a3347]">
                                                Completed
                                            </span>
                                        ) : isStaged && isConfirmed ? (
                                            <span className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-semibold bg-[#22c55e] text-slate-950 shadow-sm">
                                                <Check className="w-3.5 h-3.5" />
                                                Added
                                            </span>
                                        ) : isStaged ? (
                                            <span className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-lg text-xs font-semibold bg-amber-500/20 text-amber-300 border border-amber-500/40">
                                                <Check className="w-3.5 h-3.5" />
                                                Added
                                            </span>
                                        ) : (
                                            <button
                                                type="button"
                                                onClick={() => addCourse(course)}
                                                className={`inline-flex items-center gap-1 px-3.5 py-1.5 rounded-lg text-xs font-semibold transition-all ${
                                                    notEligible
                                                        ? 'bg-[#1e2433] text-slate-400 border border-[#2f394e] hover:border-red-500/40 hover:text-red-300'
                                                        : 'bg-[#2563EB] hover:bg-blue-500 text-white shadow-sm'
                                                }`}
                                            >
                                                <Plus className="w-3.5 h-3.5" />
                                                Add
                                            </button>
                                        )}
                                    </div>
                                </div>
                            );
                        })}
                    </div>
                </div>

                {/* RIGHT PANEL */}
                <CourseEnrollmentPanel
                    student={student}
                    courses={courses}
                    staged={staged}
                    stagedCodes={stagedCodes}
                    confirmedCodes={confirmedCodesForView}
                    stagedCredits={stagedCredits}
                    section={section}
                    sectionSlots={sectionSlots}
                    labSlots={labSlots}
                    savedSection={enrollment.section}
                    savedLab={enrollment.labSection}
                    labSection={labSection}
                    setSection={setSection}
                    setLabSection={setLabSection}
                    saving={saving}
                    onAdd={addCourse}
                    onRemove={removeCourse}
                    onAutomate={automate}
                    onClear={clearAll}
                    onConfirm={confirm}
                />
            </div>
        </div>
    );
}
