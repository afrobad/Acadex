import { useEffect, useState } from 'react';
import { ExternalLink, X } from 'lucide-react';

import { apiRequest } from '../../services/api';
import CourseProfileCard from './CourseProfileCard';
import { SEMESTER, YEAR } from './perfCommon';

/** Slide-over with one student's profile, opened from the section list. */
export default function ProfileDrawer({ studentId, courseCode, onClose, onEmail, onOpenFull }) {
    const [data, setData] = useState(null);
    const [error, setError] = useState('');

    useEffect(() => {
        let alive = true;
        setData(null);
        setError('');
        apiRequest(`/faculty/performance/students/${encodeURIComponent(studentId)}`
            + `?academicYear=${YEAR}&semester=${SEMESTER}`)
            .then((r) => alive && setData(r))
            .catch((x) => alive && setError(x.message));
        return () => { alive = false; };
    }, [studentId]);

    useEffect(() => {
        const onKey = (e) => e.key === 'Escape' && onClose();
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, [onClose]);

    const course = data?.courses.find((c) => c.courseCode === courseCode);

    return (
        <div className="pa-backdrop pa-side" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
            <aside className="pa-drawer" role="dialog" aria-modal="true" aria-label="Student profile">
                <div className="pa-drawer-bar">
                    <button className="pa-btn pa-sm" onClick={() => onOpenFull(studentId, courseCode)}>
                        <ExternalLink size={13} /> Open in Student tab
                    </button>
                    <button className="pa-x" onClick={onClose} aria-label="Close"><X size={16} /></button>
                </div>
                {error && <p className="pa-err">{error}</p>}
                {!data && !error && <div className="pa-card pa-skeleton" aria-busy="true" />}
                {data && !course && <p className="pa-err">No record for this course.</p>}
                {data && course && (
                    <CourseProfileCard student={data.student} course={course} term={data.term} onEmail={onEmail} />
                )}
            </aside>
        </div>
    );
}
