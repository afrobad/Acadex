import { useEffect, useRef, useState } from 'react';
import { CheckCircle2, Mail, X } from 'lucide-react';

import { apiRequest } from '../../services/api';

const MARK = 'Proposed meeting:';

function whenText(local) {
    if (!local) return '';
    const d = new Date(local);
    return d.toLocaleString(undefined, {
        weekday: 'long', day: 'numeric', month: 'long', hour: 'numeric', minute: '2-digit'
    });
}

/** Add, replace or remove the "Proposed meeting" line at the end of the message. */
function withAppointment(body, local) {
    const kept = body.split('\n').filter((l) => !l.startsWith(MARK)).join('\n').replace(/\n+$/, '');
    return local ? `${kept}\n\n${MARK} ${whenText(local)}` : kept;
}

function draft(kind, ctx) {
    const lines = ctx.scores
        .filter((s) => s.value != null)
        .map((s) => `- ${s.label}: ${Math.round(Number(s.value))}%`)
        .join('\n');
    const snap = lines ? `Your current standing in ${ctx.courseName} (${ctx.courseCode}):\n${lines}\n\n` : '';
    const concern = ctx.alerts.length && ctx.level !== 'ON_TRACK' && ctx.level !== 'NO_DATA'
        ? `Points of concern:\n${ctx.alerts.map((a) => `- ${a}`).join('\n')}\n\n` : '';

    return kind === 'COUNSELLING'
        ? {
            subject: `Counselling invitation: ${ctx.courseCode} (${ctx.term})`,
            body: `Dear ${ctx.name},\n\nI would like to invite you to a short counselling session about your progress in ${ctx.courseName} (${ctx.courseCode}). The goal is to understand any difficulties you are facing and agree on a plan to help you.\n\n${snap}${concern}Please reply to this email to confirm the time, or suggest another one that suits you.\n\nRegards,\n${ctx.facultyName}`
        }
        : {
            subject: `Feedback on your progress: ${ctx.courseCode} (${ctx.term})`,
            body: `Dear ${ctx.name},\n\nI am writing with feedback on your progress in ${ctx.courseName} (${ctx.courseCode}).\n\n${snap}${concern}Please get in touch if you would like to discuss this.\n\nRegards,\n${ctx.facultyName}`
        };
}

/**
 * ctx = { studentId, name, email, courseCode, courseName, level, alerts[], scores[{label,value}], term, facultyName }
 */
export default function EmailModal({ ctx, initialKind, onClose, onSent }) {
    const [kind, setKind] = useState(initialKind);
    const first = draft(initialKind, ctx);
    const [subject, setSubject] = useState(first.subject);
    const [body, setBody] = useState(first.body);
    const [appt, setAppt] = useState('');
    const [edited, setEdited] = useState(false);
    const [busy, setBusy] = useState(false);
    const [error, setError] = useState('');
    const [sent, setSent] = useState(null);
    const subjectRef = useRef(null);

    useEffect(() => {
        subjectRef.current?.focus();
        const onKey = (e) => e.key === 'Escape' && onClose();
        document.addEventListener('keydown', onKey);
        return () => document.removeEventListener('keydown', onKey);
    }, [onClose]);

    function switchKind(k) {
        setKind(k);
        if (!edited) {
            const d = draft(k, ctx);
            setSubject(d.subject);
            setBody(withAppointment(d.body, k === 'COUNSELLING' ? appt : ''));
        }
        if (k === 'FEEDBACK') setAppt('');
    }

    function changeAppt(v) {
        setAppt(v);
        setBody((b) => withAppointment(b, v));
    }

    async function send() {
        setBusy(true);
        setError('');
        try {
            const r = await apiRequest('/faculty/performance/emails', {
                method: 'POST',
                body: JSON.stringify({
                    studentId: ctx.studentId,
                    courseCode: ctx.courseCode,
                    kind,
                    subject,
                    body,
                    appointmentAt: kind === 'COUNSELLING' && appt ? appt : null
                })
            });
            setSent(r.message);
            onSent?.(r.message);
        } catch (x) {
            setError(x.message);
        } finally {
            setBusy(false);
        }
    }

    const noEmail = !ctx.email;

    return (
        <div className="pa-backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
            <div className="pa-modal" role="dialog" aria-modal="true" aria-label={`Email ${ctx.name}`}>
                {sent ? (
                    <div className="pa-sent">
                        <CheckCircle2 size={34} />
                        <h3>Email sent</h3>
                        <p>{sent}</p>
                        <button className="pa-btn pa-primary" onClick={onClose}>Done</button>
                    </div>
                ) : (
                    <>
                        <div className="pa-modal-head">
                            <div>
                                <h3>Email {ctx.name}</h3>
                                <p>{ctx.studentId} · {ctx.courseCode}</p>
                            </div>
                            <button className="pa-x" onClick={onClose} aria-label="Close"><X size={16} /></button>
                        </div>

                        <div className="pa-seg" role="tablist">
                            <button className={kind === 'COUNSELLING' ? 'on' : ''} onClick={() => switchKind('COUNSELLING')}>
                                Counselling
                            </button>
                            <button className={kind === 'FEEDBACK' ? 'on' : ''} onClick={() => switchKind('FEEDBACK')}>
                                Feedback
                            </button>
                        </div>

                        <label className="pa-field">To
                            <input readOnly value={ctx.email || 'No email address on file'} />
                        </label>

                        {kind === 'COUNSELLING' && (
                            <label className="pa-field">Appointment (optional)
                                <input type="datetime-local" value={appt} onChange={(e) => changeAppt(e.target.value)} />
                            </label>
                        )}

                        <label className="pa-field">Subject
                            <input ref={subjectRef} value={subject}
                                onChange={(e) => { setSubject(e.target.value); setEdited(true); }} />
                        </label>

                        <label className="pa-field">Message
                            <textarea rows={11} value={body}
                                onChange={(e) => { setBody(e.target.value); setEdited(true); }} />
                        </label>

                        <p className="pa-note">
                            Sent from Acadex on your behalf; the student&apos;s reply comes to your own email.
                            A record of this message is kept.
                        </p>

                        {noEmail && <p className="pa-err">This student has no email address on file.</p>}
                        {error && <p className="pa-err">{error}</p>}

                        <div className="pa-modal-actions">
                            <button className="pa-btn" onClick={onClose}>Cancel</button>
                            <button className="pa-btn pa-primary" onClick={send}
                                disabled={busy || noEmail || !subject.trim() || !body.trim()}>
                                <Mail size={14} /> {busy ? 'Sending…' : 'Send email'}
                            </button>
                        </div>
                    </>
                )}
            </div>
        </div>
    );
}
