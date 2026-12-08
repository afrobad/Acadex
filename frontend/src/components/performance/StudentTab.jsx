import { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { ArrowLeft, Search } from 'lucide-react';

import { apiRequest } from '../../services/api';
import CourseProfileCard from './CourseProfileCard';
import { LEVELS, SEMESTER, YEAR } from './perfCommon';

export default function StudentTab({ initialId, initialCourse, fromRegistration, onEmail }) {

    const [input, setInput] = useState(initialId || '');
    const [data, setData] = useState(null);
    const [error, setError] = useState('');
    const [busy, setBusy] = useState(false);
    const [courseCode, setCourseCode] = useState(initialCourse || '');

    const load = useCallback(async (id, preferred) => {
        setBusy(true);
        setError('');
        setData(null);
        try {
            const r = await apiRequest(
                `/faculty/performance/students/${encodeURIComponent(id)}`
                + `?academicYear=${YEAR}&semester=${SEMESTER}`);
            setData(r);
            setCourseCode(
                r.courses.some((c) => c.courseCode === preferred) ? preferred : r.courses[0]?.courseCode || '');
        } catch (x) {
            setError(x.message);
        } finally {
            setBusy(false);
        }
    }, []);

    // Opened from Course Registration / the Sections tab: load straight away.
    useEffect(() => {
        if (initialId) {
            setInput(initialId);
            load(initialId, initialCourse);
        }
    }, [initialId, initialCourse, load]);

    function submit(e) {
        e.preventDefault();
        const id = input.trim();
        if (id) load(id);
    }

    const course = data?.courses.find((c) => c.courseCode === courseCode);

    return (
        <div>
            <form className="pa-card pa-search" onSubmit={submit}>
                <Search size={16} />
                <input value={input} onChange={(e) => setInput(e.target.value)}
                    placeholder="Student ID, e.g. 241-35-138" aria-label="Student ID" />
                <button className="pa-btn pa-primary" disabled={busy}>{busy ? 'Loading…' : 'Analyze'}</button>
            </form>

            {fromRegistration && data && (
                <Link to="/registration" className="pa-back"><ArrowLeft size={13} /> Back to course registration</Link>
            )}

            {error && <p className="pa-err pa-mt">{error}</p>}

            {!data && !error && !busy && (
                <p className="pa-empty">
                    Enter a student ID to see their performance in every course this term, or open the
                    <b> Sections </b> tab to review a whole section.
                </p>
            )}

            {busy && <div className="pa-card pa-mt pa-skeleton" aria-busy="true" />}

            {data && data.courses.length === 0 && (
                <p className="pa-err pa-mt">
                    {data.student.fullName} has no enrolled courses for {data.term}.
                </p>
            )}

            {data && data.courses.length > 0 && (
                <>
                    <h4 className="pa-h4 pa-mt">Enrolled courses · {data.courses.length}</h4>
                    <div className="pa-chips pa-mt" role="tablist" aria-label="Enrolled courses">
                        {data.courses.map((c) => (
                            <button key={c.courseCode} role="tab" aria-selected={c.courseCode === courseCode}
                                className={c.courseCode === courseCode ? 'on' : ''}
                                onClick={() => setCourseCode(c.courseCode)}>
                                <i className={`pa-dot pa-${LEVELS[c.level].cls}`} />
                                <span className="pa-course-chip-copy">
                                    <b>{c.courseCode}</b>
                                    <small>{c.courseName} · Section {c.section}</small>
                                </span>
                            </button>
                        ))}
                    </div>
                    {course && (
                        <CourseProfileCard student={data.student} course={course} term={data.term} onEmail={onEmail} />
                    )}
                </>
            )}
        </div>
    );
}
