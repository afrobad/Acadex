import { useMemo, useState } from 'react';
import { Bell, Check, Clock3, X } from 'lucide-react';

import '../styles/facultyTools.css';

const STORAGE_KEY = 'acadex_demo_makeup_requests';
const DEPARTMENTS = [
    'Computer Science & Engineering (CSE)',
    'Software Engineering (SWE)',
    'Computing & Information System (CIS)',
    'Multimedia & Creative Technology (MCT)',
    'Information Technology & Management (ITM)',
    'Robotics and Mechatronics Engineering',
    'Artificial Intelligence and Data Engineering (AIDE)',
    'Electrical & Electronic Engineering (EEE)',
    'Information and Communication Engineering (ICE)',
    'Textile Engineering',
    'Civil Engineering',
    'Architecture',
    'Business Administration (BBA/MBA)',
    'Management',
    'Accounting',
    'Finance & Banking',
    'Marketing',
    'Innovation & Entrepreneurship',
    'Real Estate',
    'Tourism & Hospitality Management',
    'Pharmacy',
    'Public Health',
    'Nutrition and Food Engineering (NFE)',
    'Genetic Engineering and Biotechnology',
    'Environmental Science and Disaster Management (ESDM)',
    'Physical Education & Sports Science (PESS)',
    'English',
    'Law',
    'Journalism',
    'Media and Communication',
    'Development Studies',
    'Information Science and Library Management',
    'Agricultural Science',
    'Fisheries'
];
const TERMS = ['Fall 2026', 'Spring 2027', 'Summer 2027', 'Fall 2027'];
const ASSESSMENTS = ['Quiz', 'Presentation', 'Assignment', 'Midterm', 'Lab assessment', 'Other'];
const DEMO_REQUEST = {
    id: 'demo-request-001',
    demo: true,
    studentName: 'Sample student (demo)',
    studentId: 'DEMO-REQUEST-001',
    department: DEPARTMENTS[1],
    batch: '45',
    section: 'B',
    course: 'Software Engineering',
    assessment: 'Quiz',
    semester: 'Fall 2026',
    reason: 'Missed the quiz due to illness. Supporting document provided for demonstration only.',
    evidenceName: 'sample-medical-note.pdf',
    status: 'PENDING',
    createdAt: new Date().toISOString(),
    syllabus: '',
    makeupAt: '',
    room: ''
};

function readRequests() {
    const stored = window.localStorage.getItem(STORAGE_KEY);
    if (!stored) return [DEMO_REQUEST];
    const parsed = JSON.parse(stored);
    if (!Array.isArray(parsed)) {
        throw new Error('Stored demo makeup requests have an invalid format. Clear the browser storage and reload.');
    }
    return parsed;
}

function batchChoices(department) {
    if (department.includes('(SWE)')) return Array.from({ length: 10 }, (_, index) => String(index + 40));
    if (department.includes('(CSE)')) return Array.from({ length: 8 }, (_, index) => String(index + 65));
    return ['Demo batch (mapping unavailable)'];
}

export default function MakeupRequestPage() {
    const [requests, setRequests] = useState(readRequests);
    const [selectedId, setSelectedId] = useState(DEMO_REQUEST.id);
    const [error, setError] = useState('');
    const [notice, setNotice] = useState('');
    const [form, setForm] = useState({
        department: DEPARTMENTS[1],
        batch: '45',
        section: 'B',
        course: '',
        assessment: 'Quiz',
        semester: TERMS[0],
        reason: '',
        evidenceName: ''
    });

    const pendingCount = useMemo(
        () => requests.filter((request) => request.status === 'PENDING').length,
        [requests]
    );
    const selectedRequest = requests.find((request) => request.id === selectedId) || requests[0];
    const batches = batchChoices(form.department);

    function saveRequests(nextRequests) {
        try {
            window.localStorage.setItem(STORAGE_KEY, JSON.stringify(nextRequests));
            setRequests(nextRequests);
            setError('');
        } catch (saveError) {
            setError(`Could not save this browser-only demo request: ${saveError.message}`);
        }
    }

    function createDemoRequest(event) {
        event.preventDefault();
        if (!form.course.trim() || !form.reason.trim()) {
            setError('Course and reason are required to create a demo request.');
            return;
        }
        const request = {
            ...form,
            id: `demo-request-${Date.now()}`,
            demo: true,
            studentName: 'Sample student (demo)',
            studentId: `DEMO-REQUEST-${Date.now()}`,
            status: 'PENDING',
            createdAt: new Date().toISOString(),
            syllabus: '',
            makeupAt: '',
            room: ''
        };
        const nextRequests = [request, ...requests];
        saveRequests(nextRequests);
        setSelectedId(request.id);
        setNotice('Sample request added in this browser only. It was not sent by a student.');
        setForm((current) => ({ ...current, course: '', reason: '', evidenceName: '' }));
    }

    function updateRequest(changes) {
        if (!selectedRequest) return;
        const nextRequests = requests.map((request) => (
            request.id === selectedRequest.id ? { ...request, ...changes } : request
        ));
        saveRequests(nextRequests);
    }

    function decide(status) {
        if (status === 'APPROVED' && (!selectedRequest.makeupAt || !selectedRequest.room.trim())) {
            setError('Add the makeup date and room before approving this request.');
            return;
        }
        updateRequest({ status, decidedAt: new Date().toISOString() });
        setNotice(status === 'APPROVED'
            ? 'Approved in demo mode. No student email was sent.'
            : 'Declined in demo mode. No student email was sent.');
    }

    function setField(key, value) {
        setForm((current) => ({ ...current, [key]: value }));
    }

    return (
        <section className="faculty-tool-page">
            <header className="faculty-tool-header">
                <div>
                    <small className="kicker">FACULTY TOOL</small>
                    <h2 className="tool-title">Makeup Requests</h2>
                    <p className="tool-description">Review requests and record makeup assessment arrangements.</p>
                </div>
                <div className="faculty-notification">
                    <Bell size={17} /> {pendingCount} pending
                </div>
            </header>

            <p className="faculty-demo-note">
                Demonstration mode: requests are stored only in this browser. Student authentication, secure document uploads, database persistence, and email delivery are not connected.
            </p>

            <div className="faculty-tool-grid makeup-layout">
                <div className="panel">
                    <h3>Requests</h3>
                    <div className="makeup-request-list">
                        {requests.map((request) => (
                            <button type="button" className={`makeup-request-item ${request.id === selectedRequest?.id ? 'active' : ''}`}
                                key={request.id} onClick={() => setSelectedId(request.id)}>
                                <span>
                                    <strong>{request.studentName}</strong>
                                    <small>{request.course || 'Course not set'} · {request.assessment}</small>
                                </span>
                                <span className={`makeup-status ${request.status.toLowerCase()}`}>{request.status}</span>
                            </button>
                        ))}
                    </div>
                    <h3 className="makeup-form-title">Create sample request</h3>
                    <form className="makeup-form" onSubmit={createDemoRequest}>
                        <label className="faculty-field">
                            Department
                            <select value={form.department} onChange={(event) => {
                                const department = event.target.value;
                                setForm((current) => ({
                                    ...current,
                                    department,
                                    batch: batchChoices(department)[0]
                                }));
                            }}>
                                {DEPARTMENTS.map((department) => <option key={department}>{department}</option>)}
                            </select>
                        </label>
                        <div className="faculty-tool-grid two">
                            <label className="faculty-field">
                                Batch
                                <select value={form.batch} onChange={(event) => setField('batch', event.target.value)}>
                                    {batches.map((batch) => <option key={batch}>{batch}</option>)}
                                </select>
                            </label>
                            <label className="faculty-field">
                                Section
                                <select value={form.section} onChange={(event) => setField('section', event.target.value)}>
                                    {['A', 'B', 'C', 'D', 'E', 'F', 'G'].map((section) => <option key={section}>{section}</option>)}
                                </select>
                            </label>
                        </div>
                        <label className="faculty-field">
                            Course
                            <input value={form.course} onChange={(event) => setField('course', event.target.value)} />
                        </label>
                        <div className="faculty-tool-grid two">
                            <label className="faculty-field">
                                Assessment
                                <select value={form.assessment} onChange={(event) => setField('assessment', event.target.value)}>
                                    {ASSESSMENTS.map((assessment) => <option key={assessment}>{assessment}</option>)}
                                </select>
                            </label>
                            <label className="faculty-field">
                                Semester
                                <select value={form.semester} onChange={(event) => setField('semester', event.target.value)}>
                                    {TERMS.map((term) => <option key={term}>{term}</option>)}
                                </select>
                            </label>
                        </div>
                        <label className="faculty-field">
                            Reason
                            <textarea value={form.reason} onChange={(event) => setField('reason', event.target.value)} rows="3" />
                        </label>
                        <label className="faculty-field">
                            Supporting document (demo filename only)
                            <input type="file" accept=".pdf,.png,.jpg,.jpeg" onChange={(event) => {
                                const file = event.target.files?.[0];
                                if (file && file.size > 5 * 1024 * 1024) {
                                    setError('Demo attachment must be 5 MB or smaller.');
                                    event.target.value = '';
                                    return;
                                }
                                setField('evidenceName', file?.name || '');
                            }} />
                        </label>
                        {form.evidenceName && <small className="muted">Selected: {form.evidenceName} (not uploaded)</small>}
                        <button className="primary" type="submit">Add sample request</button>
                    </form>
                </div>

                <div className="panel">
                    <h3>Request review</h3>
                    {!selectedRequest ? (
                        <p className="empty">Select a request to review.</p>
                    ) : (
                        <div className="makeup-review">
                            <div className="makeup-student-heading">
                                <div>
                                    <strong>{selectedRequest.studentName}</strong>
                                    <small>{selectedRequest.studentId} · {selectedRequest.department}</small>
                                </div>
                                <span className={`makeup-status ${selectedRequest.status.toLowerCase()}`}>{selectedRequest.status}</span>
                            </div>
                            <dl className="makeup-details">
                                <div><dt>Course / section</dt><dd>{selectedRequest.course} · Batch {selectedRequest.batch}, Section {selectedRequest.section}</dd></div>
                                <div><dt>Assessment / term</dt><dd>{selectedRequest.assessment} · {selectedRequest.semester}</dd></div>
                                <div><dt>Reason</dt><dd>{selectedRequest.reason}</dd></div>
                                <div><dt>Evidence</dt><dd>{selectedRequest.evidenceName || 'None attached'} (demo only)</dd></div>
                            </dl>
                            <label className="faculty-field">
                                Makeup syllabus
                                <textarea rows="3" value={selectedRequest.syllabus || ''}
                                    onChange={(event) => updateRequest({ syllabus: event.target.value })} />
                            </label>
                            <div className="faculty-tool-grid two">
                                <label className="faculty-field">
                                    Makeup date and time
                                    <input type="datetime-local" value={selectedRequest.makeupAt || ''}
                                        onChange={(event) => updateRequest({ makeupAt: event.target.value })} />
                                </label>
                                <label className="faculty-field">
                                    Room
                                    <input value={selectedRequest.room || ''}
                                        onChange={(event) => updateRequest({ room: event.target.value })} />
                                </label>
                            </div>
                            <div className="faculty-tool-actions">
                                <button className="secondary-button approve" type="button" onClick={() => decide('APPROVED')}>
                                    <Check size={16} /> Grant permission
                                </button>
                                <button className="secondary-button decline" type="button" onClick={() => decide('DECLINED')}>
                                    <X size={16} /> Decline
                                </button>
                                {selectedRequest.status === 'PENDING' && <Clock3 size={17} aria-label="Pending decision" />}
                            </div>
                        </div>
                    )}
                </div>
            </div>
            {error && <p className="error">{error}</p>}
            {notice && <p className="faculty-success">{notice}</p>}
        </section>
    );
}
