import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import { AlertCircle, CheckCircle2 } from 'lucide-react';

import { useAuth } from '../context/AuthContext';

import StudentTab from '../components/performance/StudentTab';
import SectionsTab from '../components/performance/SectionsTab';
import ProfileDrawer from '../components/performance/ProfileDrawer';
import EmailModal from '../components/performance/EmailModal';

import '../styles/performanceAnalysis.css';

export default function PerformancePage() {

    const { faculty } = useAuth();
    const [params, setParams] = useSearchParams();

    // /performance?studentId=...  (from Course Registration) opens the Student tab for that student.
    const urlId = params.get('studentId') || '';
    const urlCourse = params.get('courseCode') || '';

    const [tab, setTab] = useState(urlId ? 'student' : 'sections');
    const [drawer, setDrawer] = useState(null);   // { studentId, courseCode }
    const [mail, setMail] = useState(null);       // email context
    const [toast, setToast] = useState(null);
    const timer = useRef(null);

    useEffect(() => { if (urlId) setTab('student'); }, [urlId]);
    useEffect(() => () => clearTimeout(timer.current), []);

    const notify = useCallback((text, type = 'success') => {
        setToast({ text, type });
        clearTimeout(timer.current);
        timer.current = setTimeout(() => setToast(null), 3800);
    }, []);

    const openMail = useCallback((ctx) => {
        setMail({ ...ctx, facultyName: faculty?.fullName || 'Faculty' });
    }, [faculty]);

    function openFull(studentId, courseCode) {
        setDrawer(null);
        setParams({ studentId, courseCode }, { replace: true });
        setTab('student');
    }

    function switchTab(t) {
        setTab(t);
        if (t === 'sections' && urlId) setParams({}, { replace: true });
    }

    return (
        <div className="pa-root">

            {toast && (
                <div className={`pa-toast ${toast.type}`} role="status">
                    {toast.type === 'warning' ? <AlertCircle size={16} /> : <CheckCircle2 size={16} />}
                    <span>{toast.text}</span>
                </div>
            )}

            <div className="pa-tabs" role="tablist">
                <button role="tab" aria-selected={tab === 'student'} className={tab === 'student' ? 'on' : ''}
                    onClick={() => switchTab('student')}>Student</button>
                <button role="tab" aria-selected={tab === 'sections'} className={tab === 'sections' ? 'on' : ''}
                    onClick={() => switchTab('sections')}>Sections</button>
            </div>

            {/* both stay mounted so filters and results survive tab switches */}
            <div hidden={tab !== 'student'}>
                <StudentTab initialId={urlId} initialCourse={urlCourse}
                    fromRegistration={!!urlId && !urlCourse} onEmail={openMail} />
            </div>
            <div hidden={tab !== 'sections'}>
                <SectionsTab onProfile={(studentId, courseCode) => setDrawer({ studentId, courseCode })}
                    onEmail={openMail} />
            </div>

            {drawer && (
                <ProfileDrawer studentId={drawer.studentId} courseCode={drawer.courseCode}
                    onClose={() => setDrawer(null)} onEmail={openMail} onOpenFull={openFull} />
            )}

            {mail && (
                <EmailModal key={`${mail.studentId}-${mail.courseCode}-${mail.kind}`} ctx={mail} initialKind={mail.kind}
                    onClose={() => setMail(null)} onSent={() => notify('Email sent.')} />
            )}
        </div>
    );
}
