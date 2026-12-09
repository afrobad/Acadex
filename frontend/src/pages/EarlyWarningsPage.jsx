import { useEffect, useMemo, useState } from 'react';
import {
    AlertTriangle,
    BookOpen,
    CalendarDays,
    CheckCircle2,
    Filter,
    Mail,
    RefreshCw,
    Search,
    ShieldAlert,
    Users,
    X,
} from 'lucide-react';

import { useAuth } from '../context/AuthContext';
import EmailModal from '../components/performance/EmailModal';
import { apiRequest } from '../services/api';
import { initials } from '../components/performance/perfCommon';
import '../styles/performanceAnalysis.css';

const TERMS = ['Fall 2026', 'Spring 2027', 'Summer 2027', 'Fall 2027'];
const DEPARTMENT_GROUPS = [
    {
        label: 'Faculty of Science and Information Technology',
        departments: [
            { value: 'cse', label: 'Computer Science & Engineering (CSE)', aliases: ['CSE', 'Computer Science and Engineering', 'Computer Science'] },
            { value: 'swe', label: 'Software Engineering (SWE)', aliases: ['SWE', 'Software Engineering'] },
            { value: 'cis', label: 'Computing & Information System (CIS)', aliases: ['CIS', 'Computing and Information System', 'Computing and Information Systems'] },
            { value: 'mct', label: 'Multimedia & Creative Technology (MCT)', aliases: ['MCT', 'Multimedia and Creative Technology'] },
            { value: 'itm', label: 'Information Technology & Management (ITM)', aliases: ['ITM', 'Information Technology and Management'] },
            { value: 'rme', label: 'Robotics and Mechatronics Engineering', aliases: ['Robotics and Mechatronics Engineering', 'Robotics and Mechatronics'] },
            { value: 'aide', label: 'Artificial Intelligence and Data Engineering (AIDE)', aliases: ['AIDE', 'Artificial Intelligence and Data Engineering'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Engineering & Technology',
        departments: [
            { value: 'eee', label: 'Electrical & Electronic Engineering (EEE)', aliases: ['EEE', 'Electrical and Electronic Engineering'] },
            { value: 'ice', label: 'Information and Communication Engineering (ICE)', aliases: ['ICE', 'Information and Communication Engineering'] },
            { value: 'textile', label: 'Textile Engineering', aliases: ['Textile Engineering'] },
            { value: 'civil', label: 'Civil Engineering', aliases: ['Civil Engineering'] },
            { value: 'architecture', label: 'Architecture', aliases: ['Architecture'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Business & Entrepreneurship',
        departments: [
            { value: 'business', label: 'Business Administration (BBA/MBA)', aliases: ['Business Administration', 'BBA', 'MBA'] },
            { value: 'management', label: 'Management', aliases: ['Management'] },
            { value: 'accounting', label: 'Accounting', aliases: ['Accounting'] },
            { value: 'finance', label: 'Finance & Banking', aliases: ['Finance and Banking', 'Finance'] },
            { value: 'marketing', label: 'Marketing', aliases: ['Marketing'] },
            { value: 'innovation', label: 'Innovation & Entrepreneurship', aliases: ['Innovation and Entrepreneurship'] },
            { value: 'real-estate', label: 'Real Estate', aliases: ['Real Estate'] },
            { value: 'tourism', label: 'Tourism & Hospitality Management', aliases: ['Tourism and Hospitality Management'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Health and Life Sciences',
        departments: [
            { value: 'pharmacy', label: 'Pharmacy', aliases: ['Pharmacy'] },
            { value: 'public-health', label: 'Public Health', aliases: ['Public Health'] },
            { value: 'nfe', label: 'Nutrition and Food Engineering (NFE)', aliases: ['NFE', 'Nutrition and Food Engineering'] },
            { value: 'geb', label: 'Genetic Engineering and Biotechnology', aliases: ['Genetic Engineering and Biotechnology'] },
            { value: 'esdm', label: 'Environmental Science and Disaster Management (ESDM)', aliases: ['ESDM', 'Environmental Science and Disaster Management'] },
            { value: 'pess', label: 'Physical Education & Sports Science (PESS)', aliases: ['PESS', 'Physical Education and Sports Science'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Humanities & Social Sciences',
        departments: [
            { value: 'english', label: 'English', aliases: ['English'] },
            { value: 'law', label: 'Law', aliases: ['Law'] },
            { value: 'journalism', label: 'Journalism', aliases: ['Journalism'] },
            { value: 'media', label: 'Media and Communication', aliases: ['Media and Communication', 'Journalism, Media and Communication'] },
            { value: 'development', label: 'Development Studies', aliases: ['Development Studies'] },
            { value: 'library-science', label: 'Information Science and Library Management', aliases: ['Information Science and Library Management'] },
        ],
    },
    {
        label: 'Faculty of Engineering · Agriculture Sciences',
        departments: [
            { value: 'agriculture', label: 'Agricultural Science', aliases: ['Agricultural Science', 'Agriculture'] },
            { value: 'fisheries', label: 'Fisheries', aliases: ['Fisheries'] },
        ],
    },
];
const DEPARTMENTS = DEPARTMENT_GROUPS.flatMap(({ departments }) => departments);
const DEPARTMENT_BATCHES = {
    cse: Array.from({ length: 8 }, (_, index) => String(index + 65)),
    swe: Array.from({ length: 10 }, (_, index) => String(index + 40)),
};
const LEVELS = {
    URGENT_REVIEW: { label: 'Urgent review', className: 'urgent' },
    MONITOR: { label: 'Monitor', className: 'monitor' },
};
const SCORE_LABELS = {
    quiz1: 'Quiz 1',
    quiz2: 'Quiz 2',
    quiz3: 'Quiz 3',
    midterm: 'Midterm',
    presentation: 'Presentation',
    assignment: 'Assignment',
    assessment1: 'Lab assessment 1',
    assessment2: 'Lab assessment 2',
    assessment3: 'Lab assessment 3',
    labPerformance: 'Lab performance',
    labEvaluation: 'Lab evaluation',
    labReport: 'Lab report',
    attendance: 'Attendance',
};

function termParts(term) {
    const match = term.match(/^(Fall|Spring|Summer)\s+(\d{4})$/);
    return match ? { semester: match[1], year: match[2] } : null;
}

function compareText(a, b) {
    return String(a ?? '').localeCompare(String(b ?? ''), undefined, { numeric: true, sensitivity: 'base' });
}

function departmentLabel(value) {
    return value?.trim() || 'Unspecified department';
}

function normalizeDepartment(value) {
    return String(value ?? '').toLowerCase().replace(/[^a-z0-9]/g, '');
}

function matchesDepartment(value, department) {
    const candidate = normalizeDepartment(value);
    return department.aliases.some((alias) => candidate.includes(normalizeDepartment(alias)));
}

function formatScore(value) {
    return value == null ? '—' : `${Number(value).toFixed(Number(value) % 1 ? 1 : 0)}%`;
}

function batchLabel(value) {
    return String(value ?? '').replace(/^B[-\s]?/i, '');
}

function normalizeBatch(value) {
    return batchLabel(value).trim().toLowerCase();
}

function warningKey(warning) {
    return [warning.department, warning.batch, warning.section, warning.courseCode].join('|');
}

function StatCard({ icon: Icon, label, value, tone = '' }) {
    return (
        <div className={`ew-stat ${tone}`}>
            <span className="ew-stat-icon"><Icon size={17} /></span>
            <span><small>{label}</small><strong>{value}</strong></span>
        </div>
    );
}

function WarningTable({ warnings, onContact }) {
    return (
        <div className="pa-table-wrap ew-table-wrap">
            <table className="pa-table ew-table">
                <thead>
                    <tr>
                        <th>Student</th>
                        <th>Warning</th>
                        <th>Attendance</th>
                        <th>Current standing</th>
                        <th>Reason for support</th>
                        <th>Action</th>
                    </tr>
                </thead>
                <tbody>
                    {warnings.map((warning) => {
                        const level = LEVELS[warning.level] ?? LEVELS.MONITOR;
                        return (
                            <tr key={`${warning.studentId}-${warning.courseCode}-${warning.section}`}>
                                <td>
                                    <span className="ew-student">
                                        <span className="pa-avatar">{initials(warning.studentName)}</span>
                                        <span>
                                            <strong>{warning.studentName}</strong>
                                            <small>{warning.studentId}</small>
                                        </span>
                                    </span>
                                </td>
                                <td><span className={`pa-pill pa-${level.className}`}>{level.label}</span></td>
                                <td>{formatScore(warning.attendance)}</td>
                                <td>{formatScore(warning.overall)}</td>
                                <td>
                                    <ul className="ew-reasons">
                                        {(warning.alerts ?? []).map((alert) => <li key={alert}>{alert}</li>)}
                                    </ul>
                                </td>
                                <td>
                                    <div className="ew-actions">
                                        <button type="button" className="pa-mini" onClick={() => onContact(warning, 'FEEDBACK')}>
                                            <Mail size={12} /> Feedback
                                        </button>
                                        <button type="button" className="pa-mini pa-p" onClick={() => onContact(warning, 'COUNSELLING')}>
                                            <ShieldAlert size={12} /> Counselling
                                        </button>
                                    </div>
                                </td>
                            </tr>
                        );
                    })}
                </tbody>
            </table>
        </div>
    );
}

export default function EarlyWarningsPage() {
    const { faculty } = useAuth();
    const [term, setTerm] = useState('Fall 2026');
    const [sections, setSections] = useState([]);
    const [warnings, setWarnings] = useState([]);
    const [reload, setReload] = useState(0);
    const [loading, setLoading] = useState(true);
    const [sectionsError, setSectionsError] = useState('');
    const [warningsError, setWarningsError] = useState('');
    const [department, setDepartment] = useState('');
    const [batch, setBatch] = useState('');
    const [section, setSection] = useState('');
    const [courseCode, setCourseCode] = useState('');
    const [riskLevel, setRiskLevel] = useState('ALL');
    const [search, setSearch] = useState('');
    const [contact, setContact] = useState(null);
    const [notice, setNotice] = useState('');

    useEffect(() => {
        const parts = termParts(term);
        if (!parts) {
            setSectionsError('');
            setWarningsError('Choose a supported academic term.');
            setLoading(false);
            return undefined;
        }

        let alive = true;
        setLoading(true);
        setSectionsError('');
        setWarningsError('');
        setSections([]);
        setWarnings([]);
        Promise.allSettled([
            apiRequest(`/faculty/performance/sections?academicYear=${parts.year}&semester=${parts.semester}`),
            apiRequest(`/faculty/performance/early-warnings?academicYear=${parts.year}&semester=${parts.semester}`),
        ])
            .then(([sectionsResult, warningsResult]) => {
                if (!alive) return;
                if (sectionsResult.status === 'fulfilled') {
                    setSections(sectionsResult.value);
                } else {
                    setSectionsError(`${sectionsResult.reason.message} (GET /faculty/performance/sections)`);
                }
                if (warningsResult.status === 'fulfilled') {
                    setWarnings(warningsResult.value);
                } else {
                    setWarningsError(`${warningsResult.reason.message} (GET /faculty/performance/early-warnings)`);
                }
            })
            .finally(() => alive && setLoading(false));

        return () => { alive = false; };
    }, [term, reload]);

    const selectedDepartment = DEPARTMENTS.find(({ value }) => value === department);
    const availableSections = useMemo(() => {
        const byKey = new Map();
        [...sections, ...warnings].forEach((item) => {
            byKey.set([item.department, item.batch, item.section, item.courseCode].join('|'), item);
        });
        return [...byKey.values()];
    }, [sections, warnings]);
    const departmentSections = useMemo(
        () => availableSections.filter((item) => !selectedDepartment || matchesDepartment(item.department, selectedDepartment)),
        [availableSections, selectedDepartment],
    );
    const batches = useMemo(
        () => DEPARTMENT_BATCHES[department]
            ?? [...new Set(departmentSections.map(({ batch: value }) => normalizeBatch(value)))].sort(compareText),
        [department, departmentSections],
    );
    const batchSections = useMemo(
        () => departmentSections.filter((item) => normalizeBatch(item.batch) === normalizeBatch(batch)),
        [departmentSections, batch],
    );
    const sectionsForBatch = useMemo(
        () => [...new Set(batchSections.map(({ section: value }) => value))].sort(compareText),
        [batchSections],
    );
    const courses = useMemo(() => {
        const found = new Map();
        batchSections.filter((item) => item.section === section)
            .forEach((item) => found.set(item.courseCode, item));
        return [...found.values()].sort((a, b) => compareText(a.courseCode, b.courseCode));
    }, [batchSections, section]);

    const filteredWarnings = useMemo(() => {
        const query = search.trim().toLowerCase();
        return warnings.filter((item) => (
            (!selectedDepartment || matchesDepartment(item.department, selectedDepartment))
            && (!batch || normalizeBatch(item.batch) === normalizeBatch(batch))
            && (!section || item.section === section)
            && (!courseCode || item.courseCode === courseCode)
            && (riskLevel === 'ALL' || item.level === riskLevel)
            && (!query || `${item.studentName} ${item.studentId} ${item.courseCode} ${item.courseName}`
                .toLowerCase().includes(query))
        ));
    }, [warnings, selectedDepartment, batch, section, courseCode, riskLevel, search]);

    const groupedWarnings = useMemo(() => {
        const groups = new Map();
        filteredWarnings.forEach((warning) => {
            const key = warningKey(warning);
            if (!groups.has(key)) groups.set(key, { ...warning, students: [] });
            groups.get(key).students.push(warning);
        });
        return [...groups.values()].sort((a, b) => (
            compareText(a.department, b.department)
            || compareText(a.batch, b.batch)
            || compareText(a.section, b.section)
            || compareText(a.courseCode, b.courseCode)
        ));
    }, [filteredWarnings]);

    const urgentCount = filteredWarnings.filter(({ level }) => level === 'URGENT_REVIEW').length;
    const monitorCount = filteredWarnings.filter(({ level }) => level === 'MONITOR').length;

    function clearFilters() {
        setDepartment('');
        setBatch('');
        setSection('');
        setCourseCode('');
        setRiskLevel('ALL');
        setSearch('');
    }

    function openContact(warning, kind) {
        setContact({
            studentId: warning.studentId,
            name: warning.studentName,
            email: warning.email,
            courseCode: warning.courseCode,
            courseName: warning.courseName,
            level: warning.level,
            alerts: warning.alerts ?? [],
            scores: Object.entries(warning.scores ?? {})
                .filter(([, value]) => value != null)
                .map(([key, value]) => ({ label: SCORE_LABELS[key] ?? key, value })),
            term: warning.term,
            facultyName: faculty?.fullName || 'Faculty',
            kind,
        });
    }

    return (
        <div className="pa-root ew-page">
            <header className="ew-heading">
                <div>
                    <span className="ew-eyebrow"><ShieldAlert size={14} /> FACULTY SUPPORT WORKSPACE</span>
                    <h2>Early Warnings</h2>
                    <p>Find students who may need academic support in courses and sections assigned to you.</p>
                </div>
                <label className="ew-term-select">
                    <CalendarDays size={16} />
                    <span>ACADEMIC TERM</span>
                    <select value={term} onChange={(event) => {
                        setTerm(event.target.value);
                        setDepartment('');
                        setBatch('');
                        setSection('');
                        setCourseCode('');
                    }}>
                        {TERMS.map((value) => <option key={value}>{value}</option>)}
                    </select>
                </label>
            </header>

            {sectionsError && (
                <p className="pa-err" role="alert">
                    Assigned section filters could not be loaded: {sectionsError}. Department options remain available.
                </p>
            )}
            {warningsError && (
                <p className="pa-err" role="alert">
                    Student warnings could not be loaded: {warningsError}. {warningsError.includes('403')
                        ? 'The API security layer rejected this request. The signed-in account must have ROLE_FACULTY, ROLE_ACADEMIC_MENTOR, or ROLE_ADMIN; check the backend JWT authentication log.'
                        : warningsError.includes('401')
                            ? 'Your sign-in token is missing or expired. Sign out and sign in again.'
                        : 'Check the faculty API authorization and server response.'}
                </p>
            )}

            <div className="ew-stats">
                <StatCard icon={Users} label="STUDENTS NEEDING SUPPORT" value={warningsError ? '—' : filteredWarnings.length} />
                <StatCard icon={AlertTriangle} label="URGENT REVIEW" value={warningsError ? '—' : urgentCount} tone="urgent" />
                <StatCard icon={BookOpen} label="MONITOR" value={warningsError ? '—' : monitorCount} tone="monitor" />
                <StatCard icon={CheckCircle2} label="ASSIGNED SECTIONS" value={availableSections.length} tone="sections" />
            </div>

            <section className="pa-card ew-filter-card" aria-label="Filter warning list">
                <div className="ew-filter-heading">
                    <span><Filter size={15} /> FILTER STUDENTS</span>
                    <button type="button" className="ew-clear" onClick={clearFilters}>
                        <X size={13} /> Clear filters
                    </button>
                </div>
                <div className="ew-filters">
                    <label>Department
                        <select value={department} onChange={(event) => {
                            setDepartment(event.target.value);
                            setBatch('');
                            setSection('');
                            setCourseCode('');
                        }} disabled={loading}>
                            <option value="">All departments</option>
                            {DEPARTMENT_GROUPS.map(({ label, departments: groupedDepartments }) => (
                                <optgroup label={label} key={label}>
                                    {groupedDepartments.map(({ value, label: departmentName }) => (
                                        <option value={value} key={value}>{departmentName}</option>
                                    ))}
                                </optgroup>
                            ))}
                        </select>
                    </label>
                    <label>Batch
                        <select value={batch} onChange={(event) => {
                            setBatch(event.target.value);
                            setSection('');
                            setCourseCode('');
                        }} disabled={loading || !department}>
                            <option value="">All batches</option>
                            {batches.map((value) => <option value={value} key={value}>Batch {batchLabel(value)}</option>)}
                        </select>
                    </label>
                    <label>Section
                        <select value={section} onChange={(event) => {
                            setSection(event.target.value);
                            setCourseCode('');
                        }} disabled={loading || !batch}>
                            <option value="">All sections</option>
                            {sectionsForBatch.map((value) => <option key={value}>{value}</option>)}
                        </select>
                    </label>
                    <label>Course
                        <select value={courseCode} onChange={(event) => setCourseCode(event.target.value)} disabled={loading || !section}>
                            <option value="">All assigned courses</option>
                            {courses.map(({ courseCode: code, courseName, lab }) => (
                                <option key={code} value={code}>{code} · {courseName}{lab ? ' (Lab)' : ''}</option>
                            ))}
                        </select>
                    </label>
                    <label>Risk level
                        <select value={riskLevel} onChange={(event) => setRiskLevel(event.target.value)} disabled={loading}>
                            <option value="ALL">All warnings</option>
                            <option value="URGENT_REVIEW">Urgent review</option>
                            <option value="MONITOR">Monitor</option>
                        </select>
                    </label>
                    <label className="ew-search"><span>Search students</span>
                        <span className="ew-search-input"><Search size={14} />
                            <input value={search} onChange={(event) => setSearch(event.target.value)} placeholder="Name, ID or course" />
                        </span>
                    </label>
                </div>
            </section>

            {loading ? (
                <div className="pa-card pa-skeleton ew-loading" aria-busy="true" />
            ) : warningsError ? (
                <div className="pa-empty ew-empty">
                    <AlertTriangle size={22} />
                    <strong>Warning data is unavailable</strong>
                    <span>See the API error above. No authorization checks were bypassed.</span>
                </div>
            ) : sectionsError && sections.length === 0 && warnings.length === 0 ? (
                <div className="pa-empty ew-empty">
                    <AlertTriangle size={22} />
                    <strong>Assigned sections are unavailable</strong>
                    <span>See the API error above. Department options remain available while access is checked.</span>
                </div>
            ) : sections.length === 0 && warnings.length === 0 ? (
                <div className="pa-empty ew-empty">
                    <BookOpen size={22} />
                    <strong>No assigned course sections for {term}</strong>
                    <span>Once course assignments are available, section risk indicators will appear here.</span>
                </div>
            ) : filteredWarnings.length === 0 ? (
                <div className="pa-empty ew-empty">
                    <CheckCircle2 size={22} />
                    <strong>No students need attention for these filters</strong>
                    <span>Only enrolled students in your assigned course sections are included.</span>
                </div>
            ) : (
                <div className="ew-groups">
                    {groupedWarnings.map((group) => (
                        <section className="pa-card ew-group" key={warningKey(group)}>
                            <header className="ew-group-heading">
                                <div>
                                    <span className="ew-group-meta">{departmentLabel(group.department)} · Batch {batchLabel(group.batch)} · Section {group.section}</span>
                                    <h3>{group.courseCode} · {group.courseName}</h3>
                                    <small>{group.lab ? 'Lab section' : 'Theory section'} · {group.term}</small>
                                </div>
                                <span className="ew-group-count">
                                    <Users size={14} /> {group.students.length} student{group.students.length === 1 ? '' : 's'}
                                </span>
                            </header>
                            <WarningTable warnings={group.students} onContact={openContact} />
                        </section>
                    ))}
                </div>
            )}

            <p className="ew-footnote">
                Warning levels use the same transparent attendance, assessment, and missing-assessment rules as Performance Analysis.
                Review each student’s situation before deciding on support or counselling.
                <button type="button" className="ew-refresh" onClick={() => setReload((value) => value + 1)}>
                    <RefreshCw size={13} /> Refresh
                </button>
            </p>

            {contact && (
                <EmailModal
                    key={`${contact.studentId}-${contact.courseCode}-${contact.kind}`}
                    ctx={contact}
                    initialKind={contact.kind}
                    onClose={() => setContact(null)}
                    onSent={(message) => { setNotice(message); setContact(null); }}
                />
            )}
            {notice && (
                <div className="pa-toast success" role="status">
                    <CheckCircle2 size={16} />
                    <span>{notice}</span>
                    <button type="button" aria-label="Dismiss notification" onClick={() => setNotice('')}><X size={14} /></button>
                </div>
            )}
        </div>
    );
}
