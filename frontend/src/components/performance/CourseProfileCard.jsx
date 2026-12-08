import { AlertTriangle, CalendarClock, Mail } from 'lucide-react';

import LevelPill from './LevelPill';
import { pct, pct1 } from './perfCommon';

export default function CourseProfileCard({ student, course, term, onEmail }) {
    const bad = course.level === 'URGENT_REVIEW' || course.level === 'MONITOR';

    const ctx = (kind) => ({
        kind,
        studentId: student.studentId,
        name: student.fullName,
        email: student.email,
        courseCode: course.courseCode,
        courseName: course.courseName,
        level: course.level,
        alerts: course.alerts,
        scores: course.components.map((c) => ({ label: c.label, value: c.value })),
        term
    });

    return (
        <section className="pa-card pa-profile">
            <div className="pa-profile-head">
                <div>
                    <h3>Performance Profile · {student.fullName}</h3>
                    <p>{student.studentId} · {student.department} · {term}</p>
                    <p className="pa-course-line">
                        {course.courseCode} · {course.courseName} · {course.lab ? 'Lab' : 'Section'} {course.section}
                        <span className={`pa-type ${course.lab ? 'lab' : ''}`}>{course.lab ? 'Lab' : 'Theory'}</span>
                    </p>
                </div>
                <LevelPill level={course.level} />
            </div>

            <div className="pa-profile-body">
                <div>
                    {course.components.map((c) => {
                        const low = c.value != null && c.value < c.alertBelow;
                        const watch = c.value != null && !low && c.value < c.watchBelow;
                        return (
                            <div className="pa-bar-row" key={c.key}>
                                <div className="pa-bar-top">
                                    <span>{c.label}</span>
                                    <b className={low ? 'pa-low' : watch ? 'pa-watch' : ''}>{pct(c.value)}</b>
                                </div>
                                <div className="pa-track" title={`Alert below ${c.alertBelow}% · watch below ${c.watchBelow}%`}>
                                    <i className={low ? 'low' : watch ? 'watch' : ''} style={{ width: `${c.value ?? 0}%` }} />
                                    <span className="pa-tick" style={{ left: `${c.alertBelow}%` }} />
                                </div>
                            </div>
                        );
                    })}
                    <p className="pa-note">The marker on each bar is the alert threshold.</p>
                </div>

                <div>
                    <div className="pa-rank-box">
                        <div><span>Overall</span><b>{pct1(course.overall)}</b></div>
                        <div><span>Rank in section</span>
                            <b>{course.rank ? `${course.rank} / ${course.sectionSize}` : '—'}</b></div>
                    </div>

                    <h4>Explainable alerts</h4>
                    <ul className="pa-alerts">
                        {(course.alerts.length ? course.alerts : ['No alerts. All indicators are above the configured thresholds.'])
                            .map((a) => (
                                <li key={a}>{bad && <AlertTriangle size={14} className="pa-warn" />}{a}</li>
                            ))}
                    </ul>
                    <p className="pa-reco">{course.recommendation}</p>
                </div>
            </div>

            <div className="pa-actions">
                <button className="pa-btn pa-primary" onClick={() => onEmail(ctx('FEEDBACK'))}>
                    <Mail size={14} /> Draft student email
                </button>
                <button className="pa-btn" onClick={() => onEmail(ctx('COUNSELLING'))}>
                    <CalendarClock size={14} /> Request counselling
                </button>
            </div>
        </section>
    );
}
