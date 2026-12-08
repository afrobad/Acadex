import { useEffect, useMemo, useState } from 'react';
import { Search } from 'lucide-react';

import { apiRequest } from '../../services/api';
import SectionDetailView from './SectionDetailView';
import { SEMESTER, YEAR, pct1, sectionSort } from './perfCommon';

export default function SectionsTab({ onProfile, onEmail }) {

    const [list, setList] = useState(null);
    const [batchOptions, setBatchOptions] = useState([]);
    const [error, setError] = useState('');
    const [batch, setBatch] = useState('');
    const [courseCode, setCourseCode] = useState('');
    const [section, setSection] = useState('');
    const [detail, setDetail] = useState(null);
    const [detailError, setDetailError] = useState('');
    const [loadingDetail, setLoadingDetail] = useState(false);
    const [q, setQ] = useState('');

    useEffect(() => {
        Promise.all([
            apiRequest(`/faculty/performance/sections?academicYear=${YEAR}&semester=${SEMESTER}`),
            apiRequest(`/faculty/performance/batches?academicYear=${YEAR}&semester=${SEMESTER}`)
        ])
            .then(([assignedSections, allBatches]) => {
                setList(assignedSections);
                setBatchOptions(allBatches || []);
            })
            .catch((x) => setError(x.message));
    }, []);

    const batches = useMemo(
        () => [...new Set(batchOptions.length ? batchOptions : (list || []).map((x) => x.batch))]
            .sort((a, b) => a.localeCompare(b, undefined, { numeric: true })),
        [batchOptions, list]);

    const courses = useMemo(() => {
        const m = new Map();
        (list || []).filter((x) => x.batch === batch)
            .forEach((x) => m.set(x.courseCode, { code: x.courseCode, name: x.courseName, lab: x.lab }));
        return [...m.values()].sort((a, b) => a.code.localeCompare(b.code));
    }, [list, batch]);

    const sections = useMemo(
        () => (list || []).filter((x) => x.batch === batch && x.courseCode === courseCode)
            .map((x) => x.section).sort(sectionSort),
        [list, batch, courseCode]);

    // Cascading selects: pick the only option automatically.
    useEffect(() => {
        if (batch && courses.length === 1 && !courseCode) setCourseCode(courses[0].code);
    }, [batch, courses, courseCode]);
    useEffect(() => {
        if (courseCode && sections.length === 1 && !section) setSection(sections[0]);
    }, [courseCode, sections, section]);

    useEffect(() => {
        if (!(batch && courseCode && section)) { setDetail(null); return undefined; }
        let alive = true;
        setLoadingDetail(true);
        setDetailError('');
        apiRequest(`/faculty/performance/sections/detail?batch=${encodeURIComponent(batch)}`
            + `&courseCode=${encodeURIComponent(courseCode)}&section=${encodeURIComponent(section)}`
            + `&academicYear=${YEAR}&semester=${SEMESTER}`)
            .then((d) => alive && setDetail(d))
            .catch((x) => alive && (setDetail(null), setDetailError(x.message)))
            .finally(() => alive && setLoadingDetail(false));
        return () => { alive = false; };
    }, [batch, courseCode, section]);

    function pick(x) {
        setBatch(x.batch); setCourseCode(x.courseCode); setSection(x.section);
    }
    function clear() { setBatch(''); setCourseCode(''); setSection(''); setDetail(null); }

    const overview = useMemo(() => {
        const term = q.trim().toLowerCase();
        return (list || [])
            .filter((x) => !term || `${x.courseCode} ${x.courseName} ${x.batch} ${x.section}`.toLowerCase().includes(term))
            .sort((a, b) => (b.urgent + b.monitor) - (a.urgent + a.monitor));
    }, [list, q]);

    const totals = useMemo(() => (list || []).reduce((t, x) => ({
        sections: t.sections + 1, students: t.students + x.students,
        urgent: t.urgent + x.urgent, attention: t.attention + x.urgent + x.monitor
    }), { sections: 0, students: 0, urgent: 0, attention: 0 }), [list]);

    const opt = (v, l) => <option key={v} value={v}>{l}</option>;
    // The database may store batches as B-41; the faculty-facing selector uses Batch 41.
    const batchLabel = (value) => String(value || '').replace(/^B[-\s]?/i, '');

    return (
        <div>
            <section className="pa-card pa-filters">
                <label>Batch
                    <select value={batch} disabled={!list}
                        onChange={(e) => { setBatch(e.target.value); setCourseCode(''); setSection(''); }}>
                        <option value="">Select batch</option>
                        {batches.map((b) => opt(b, `Batch ${batchLabel(b)}`))}
                    </select>
                </label>
                <label>Course
                    <select value={courseCode} disabled={!batch}
                        onChange={(e) => { setCourseCode(e.target.value); setSection(''); }}>
                        <option value="">Select course</option>
                        {courses.map((c) => opt(c.code, `${c.code} · ${c.name}${c.lab ? ' (Lab)' : ''}`))}
                    </select>
                </label>
                <label>{courses.find((c) => c.code === courseCode)?.lab ? 'Lab section' : 'Section'}
                    <select value={section} disabled={!courseCode} onChange={(e) => setSection(e.target.value)}>
                        <option value="">Select section</option>
                        {sections.map((s) => opt(s, s))}
                    </select>
                </label>
                {(batch || courseCode) && <button className="pa-btn" onClick={clear}>All sections</button>}
            </section>

            {batch && courses.length > 0 && !courseCode && (
                <p className="pa-empty">Select a course assigned to you in Batch {batchLabel(batch)}.</p>
            )}
            {batch && courseCode && sections.length > 0 && !section && (
                <p className="pa-empty">Select one of your assigned sections for {courseCode}.</p>
            )}
            {batch && courses.length === 0 && (
                <p className="pa-empty">
                    No courses of Batch {batchLabel(batch)} assigned to you for {SEMESTER} {YEAR}
                    (current semester).
                </p>
            )}
            {batch && courseCode && sections.length === 0 && (
                <p className="pa-empty">
                    No sections of {courseCode} in Batch {batchLabel(batch)} are assigned to you for {SEMESTER} {YEAR}.
                </p>
            )}

            {error && <p className="pa-err pa-mt">{error}</p>}
            {detailError && <p className="pa-err pa-mt">{detailError}</p>}
            {(!list && !error) && <div className="pa-card pa-mt pa-skeleton" aria-busy="true" />}
            {loadingDetail && <div className="pa-card pa-mt pa-skeleton" aria-busy="true" />}

            {detail && !loadingDetail && (
                <SectionDetailView key={`${detail.batch}-${detail.courseCode}-${detail.section}`}
                    detail={detail} onBack={clear}
                    onProfile={(id) => onProfile(id, detail.courseCode)} onEmail={onEmail} />
            )}

            {list && !batch && !detail && !loadingDetail && (
                <>
                    {list.length === 0 ? (
                        <p className="pa-empty">
                            No sections are assigned to you for {SEMESTER} {YEAR} yet.
                        </p>
                    ) : (
                        <>
                            <div className="pa-metrics pa-mt">
                                <div className="pa-metric pa-card"><span>My sections</span><b>{totals.sections}</b></div>
                                <div className="pa-metric pa-card"><span>Students</span><b>{totals.students}</b></div>
                                <div className="pa-metric pa-card"><span>Need attention</span>
                                    <b className={totals.attention ? 'pa-low' : ''}>{totals.attention}</b>
                                    <small>{totals.urgent} in the danger zone</small></div>
                            </div>

                            <section className="pa-card pa-mt">
                                <div className="pa-tool">
                                    <div>
                                        <h4 className="pa-h4">My sections this semester</h4>
                                        <p className="pa-note">Sorted by who needs attention most. Click a row, or use the filters above.</p>
                                    </div>
                                    <label className="pa-find"><Search size={13} />
                                        <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Find course, batch, section" />
                                    </label>
                                </div>
                                <div className="pa-table-wrap">
                                    <table className="pa-table pa-click">
                                        <thead>
                                            <tr><th>Batch</th><th>Section</th><th>Course</th><th>Students</th>
                                                <th>Avg attendance</th><th>Average Performance</th><th>Risk</th><th>Needs attention</th></tr>
                                        </thead>
                                        <tbody>
                                            {overview.map((x) => {
                                                const need = x.urgent + x.monitor;
                                                const n = Math.max(1, x.students);
                                                return (
                                                    <tr key={`${x.batch}${x.courseCode}${x.section}`} tabIndex={0}
                                                        onClick={() => pick(x)}
                                                        onKeyDown={(e) => e.key === 'Enter' && pick(x)}>
                                                        <td>{x.batch}</td>
                                                        <td>{x.section}<span className={`pa-type ${x.lab ? 'lab' : ''}`}>{x.lab ? 'Lab' : 'Theory'}</span></td>
                                                        <td><b className="pa-code">{x.courseCode}</b><small className="pa-sub">{x.courseName}</small></td>
                                                        <td>{x.students}</td>
                                                        <td>{pct1(x.avgAttendance)}</td>
                                                        <td>{pct1(x.avgOverall)}</td>
                                                        <td>
                                                            <div className="pa-mini-stack" title={`${x.urgent} urgent · ${x.monitor} monitor · ${x.onTrack} on track · ${x.noData} no data`}>
                                                                <i className="pa-seg-urgent" style={{ width: `${(x.urgent / n) * 100}%` }} />
                                                                <i className="pa-seg-monitor" style={{ width: `${(x.monitor / n) * 100}%` }} />
                                                                <i className="pa-seg-ontrack" style={{ width: `${(x.onTrack / n) * 100}%` }} />
                                                                <i className="pa-seg-nodata" style={{ width: `${(x.noData / n) * 100}%` }} />
                                                            </div>
                                                        </td>
                                                        <td>{need ? <span className="pa-pill pa-urgent pa-sm">{need}</span> : <span className="pa-muted">0</span>}</td>
                                                    </tr>
                                                );
                                            })}
                                        </tbody>
                                    </table>
                                </div>
                            </section>
                        </>
                    )}
                </>
            )}
        </div>
    );
}
