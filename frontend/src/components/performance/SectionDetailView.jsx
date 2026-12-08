import { useMemo, useState } from 'react';
import { ArrowDown, ArrowLeft, ArrowUp, Eye, Mail, Search, Trophy } from 'lucide-react';

import LevelPill from './LevelPill';
import { LEVELS, initials, pct, pct1, scoreClass } from './perfCommon';

const FILTERS = [
    ['all', 'All students'],
    ['attention', 'Needs attention'],
    ['URGENT_REVIEW', 'Urgent'],
    ['MONITOR', 'Monitor'],
    ['ON_TRACK', 'On track'],
    ['NO_DATA', 'No data']
];

const medal = (r) => (r === 1 ? 'gold' : r === 2 ? 'silver' : r === 3 ? 'bronze' : '');

export default function SectionDetailView({ detail, onBack, onProfile, onEmail }) {
    const [tab, setTab] = useState('students');
    const [filter, setFilter] = useState('all');
    const [q, setQ] = useState('');
    const [sort, setSort] = useState({ key: 'status', dir: 1 });
    const [topKey, setTopKey] = useState(detail.components[0].key);

    const { summary: s } = detail;

    const counts = {
        all: s.students, attention: s.needAttention, URGENT_REVIEW: s.urgent,
        MONITOR: s.monitor, ON_TRACK: s.onTrack, NO_DATA: s.noData
    };

    const rows = useMemo(() => {
        const term = q.trim().toLowerCase();
        const list = detail.students.filter((x) =>
            (filter === 'all'
                || (filter === 'attention' && (x.level === 'URGENT_REVIEW' || x.level === 'MONITOR'))
                || x.level === filter)
            && (!term || `${x.name} ${x.studentId}`.toLowerCase().includes(term)));

        const val = (x) => {
            if (sort.key === 'name') return x.name.toLowerCase();
            if (sort.key === 'overall') return x.overall ?? -1;
            if (sort.key === 'status') return LEVELS[x.level].order;
            return x.scores[sort.key] ?? -1;
        };
        return [...list].sort((a, b) => {
            const va = val(a), vb = val(b);
            const c = va < vb ? -1 : va > vb ? 1 : 0;
            // default view: most urgent first, then lowest overall
            return (c * sort.dir) || ((a.overall ?? 999) - (b.overall ?? 999));
        });
    }, [detail, filter, q, sort]);

    const ranking = useMemo(() => {
        const ranked = detail.students.filter((x) => x.rank != null).sort((a, b) => a.rank - b.rank);
        return [...ranked, ...detail.students.filter((x) => x.rank == null)];
    }, [detail]);

    const top = detail.topPerformers.find((t) => t.key === topKey);

    function emailFor(x, kind) {
        onEmail({
            kind: kind || (x.level === 'URGENT_REVIEW' ? 'COUNSELLING' : 'FEEDBACK'),
            studentId: x.studentId, name: x.name, email: x.email,
            courseCode: detail.courseCode, courseName: detail.courseName,
            level: x.level, alerts: x.alerts, term: detail.term,
            scores: detail.components.map((c) => ({ label: c.label, value: x.scores[c.key] }))
        });
    }

    function setSortKey(key) {
        setSort((p) => (p.key === key ? { key, dir: -p.dir } : { key, dir: key === 'name' ? 1 : key === 'status' ? 1 : -1 }));
    }

    const Th = ({ k, children }) => (
        <th>
            <button className={`pa-th${sort.key === k ? ' on' : ''}`} onClick={() => setSortKey(k)}>
                {children}
                {sort.key === k && (sort.dir === 1 ? <ArrowUp size={11} /> : <ArrowDown size={11} />)}
            </button>
        </th>
    );

    const segs = [
        ['URGENT_REVIEW', s.urgent], ['MONITOR', s.monitor], ['ON_TRACK', s.onTrack], ['NO_DATA', s.noData]
    ];

    function pickLevel(level) {
        setFilter(level);
        setTab('students');
    }

    return (
        <div>
            <button className="pa-back" onClick={onBack}><ArrowLeft size={13} /> All sections</button>

            <section className="pa-card pa-mt">
                <div className="pa-profile-head">
                    <div>
                        <h3>{detail.courseCode} · {detail.courseName}</h3>
                        <p>
                            Batch {detail.batch} · {detail.lab ? 'Lab section' : 'Section'} {detail.section} · {detail.term}
                            <span className={`pa-type ${detail.lab ? 'lab' : ''}`}>{detail.lab ? 'Lab' : 'Theory'}</span>
                        </p>
                    </div>
                </div>

                <div className="pa-metrics">
                    <div className="pa-metric"><span>Students</span><b>{s.students}</b>
                        {s.noData > 0 && <small>{s.noData} without data</small>}</div>
                    <div className="pa-metric"><span>Average Performance</span><b>{pct1(s.avgOverall)}</b></div>
                    <div className="pa-metric"><span>Need attention</span><b className={s.needAttention ? 'pa-low' : ''}>{s.needAttention}</b>
                        <small>{s.urgent} urgent · {s.monitor} monitor</small></div>
                    <div className="pa-metric"><span>On track</span><b>{s.onTrack}</b></div>
                </div>
            </section>

            <div className="pa-two pa-mt">
                <section className="pa-card">
                    <h4 className="pa-h4">Student risk distribution</h4>
                    <div className="pa-risk-wheel-wrap">
                        <div
                            className="pa-risk-wheel"
                            role="img"
                            aria-label={`${s.urgent} urgent, ${s.monitor} monitor, ${s.onTrack} on track, ${s.noData} no data`}
                            style={{
                                '--urgent-end': `${s.students ? s.urgent / s.students * 100 : 0}%`,
                                '--monitor-end': `${s.students ? (s.urgent + s.monitor) / s.students * 100 : 0}%`,
                                '--ontrack-end': `${s.students ? (s.urgent + s.monitor + s.onTrack) / s.students * 100 : 0}%`
                            }}
                        >
                            <div className="pa-risk-wheel-center">
                                <b>{s.students}</b>
                                <span>Students</span>
                            </div>
                        </div>
                        <div className="pa-risk-wheel-legend">
                            {segs.map(([lvl, n]) => (
                                <button key={lvl} onClick={() => pickLevel(lvl)}>
                                    <i className={`pa-dot pa-${LEVELS[lvl].cls}`} />
                                    <span>{LEVELS[lvl].label}</span>
                                    <b>{n}</b>
                                    <small>{s.students ? Math.round(n / s.students * 100) : 0}%</small>
                                </button>
                            ))}
                        </div>
                    </div>
                    <div className="pa-legend">
                        {segs.map(([lvl, n]) => (
                            <button key={lvl} onClick={() => pickLevel(lvl)}>
                                <i className={`pa-dot pa-${LEVELS[lvl].cls}`} />{LEVELS[lvl].label}<b>{n}</b>
                            </button>
                        ))}
                    </div>
                    <p className="pa-note">
                        {s.urgent > 0
                            ? `${s.urgent} student${s.urgent > 1 ? 's are' : ' is'} in the danger zone. Click a group to list them.`
                            : 'No student is in the danger zone.'}
                    </p>
                </section>

                <section className="pa-card">
                    <h4 className="pa-h4">Section averages</h4>
                    {detail.averages.map((a) => (
                        <div className="pa-bar-row pa-tight" key={a.key}>
                            <div className="pa-bar-top"><span>{a.label}</span>
                                <b className={scoreClass(a.key, a.avg == null ? null : Number(a.avg))}>{pct1(a.avg)}</b></div>
                            <div className="pa-track"><i className={scoreClass(a.key, a.avg == null ? null : Number(a.avg)) === 'pa-low' ? 'low' : ''}
                                style={{ width: `${a.avg ?? 0}%` }} /></div>
                        </div>
                    ))}
                </section>
            </div>

            <section className="pa-card pa-mt">
                <div className="pa-subtabs" role="tablist">
                    {[['students', 'Students'], ['ranking', 'Overall ranking'], ['top', 'Top performers']].map(([k, l]) => (
                        <button key={k} role="tab" aria-selected={tab === k} className={tab === k ? 'on' : ''}
                            onClick={() => setTab(k)}>{l}</button>
                    ))}
                </div>

                {tab === 'students' && (
                    <>
                        <div className="pa-tool">
                            <div className="pa-fl">
                                {FILTERS.map(([k, l]) => (
                                    <button key={k} className={filter === k ? 'on' : ''} onClick={() => setFilter(k)}>
                                        {l}<span>{counts[k]}</span>
                                    </button>
                                ))}
                            </div>
                            <label className="pa-find"><Search size={13} />
                                <input value={q} onChange={(e) => setQ(e.target.value)} placeholder="Find name or ID" />
                            </label>
                        </div>

                        {rows.length === 0 ? (
                            <p className="pa-empty">No students match this filter.</p>
                        ) : (
                            <div className="pa-table-wrap">
                                <table className="pa-table">
                                    <thead>
                                        <tr>
                                            <Th k="name">Student</Th>
                                            <Th k="overall">Overall</Th>
                                            {detail.components.map((c) => <Th key={c.key} k={c.key}>{c.label}</Th>)}
                                            <Th k="status">Status</Th>
                                            <th>Why</th>
                                            <th />
                                        </tr>
                                    </thead>
                                    <tbody>
                                        {rows.map((x) => {
                                            const c = LEVELS[x.level].cls;
                                            return (
                                                <tr key={x.studentId} className={`pa-tr-${c}`}>
                                                    <td>
                                                        <button className="pa-name" onClick={() => onProfile(x.studentId)}>
                                                            <span className="pa-avatar">{initials(x.name)}</span>
                                                            <span><b>{x.name}</b><small>{x.studentId}</small></span>
                                                        </button>
                                                    </td>
                                                    <td><b>{pct1(x.overall)}</b></td>
                                                    {detail.components.map((cm) => (
                                                        <td key={cm.key} className={scoreClass(cm.key, x.scores[cm.key])}>
                                                            {pct(x.scores[cm.key])}
                                                        </td>
                                                    ))}
                                                    <td><LevelPill level={x.level} small /></td>
                                                    <td className="pa-why">
                                                        {x.alerts[0]}
                                                        {x.alerts.length > 1 && <span className="pa-more" title={x.alerts.slice(1).join('\n')}>+{x.alerts.length - 1}</span>}
                                                    </td>
                                                    <td className="pa-ra">
                                                        <button className="pa-mini" onClick={() => onProfile(x.studentId)}>
                                                            <Eye size={12} /> Profile
                                                        </button>
                                                        <button className="pa-mini pa-p" disabled={!x.email}
                                                            title={x.email ? 'Email this student' : 'No email address on file'}
                                                            onClick={() => emailFor(x)}>
                                                            <Mail size={12} /> Email
                                                        </button>
                                                    </td>
                                                </tr>
                                            );
                                        })}
                                    </tbody>
                                </table>
                            </div>
                        )}
                    </>
                )}

                {tab === 'ranking' && (
                    <ol className="pa-rank-list">
                        {ranking.map((x) => (
                            <li key={x.studentId} className={x.rank == null ? 'off' : ''}>
                                <span className={`pa-rk ${medal(x.rank)}`}>{x.rank ?? '–'}</span>
                                <button className="pa-name" onClick={() => onProfile(x.studentId)}>
                                    <span className="pa-avatar">{initials(x.name)}</span>
                                    <span><b>{x.name}</b><small>{x.studentId}</small></span>
                                </button>
                                <div className="pa-rank-bar">
                                    <div className="pa-track"><i className={x.level === 'URGENT_REVIEW' ? 'low' : ''} style={{ width: `${x.overall ?? 0}%` }} /></div>
                                </div>
                                <b className="pa-rank-score">{pct1(x.overall)}</b>
                                <LevelPill level={x.level} small />
                            </li>
                        ))}
                    </ol>
                )}

                {tab === 'top' && (
                    <>
                        <div className="pa-best">
                            {detail.topPerformers.map((t) => (
                                <button key={t.key} className={topKey === t.key ? 'on' : ''} onClick={() => setTopKey(t.key)}>
                                    <span>{t.label}</span>
                                    <b>{t.students[0] ? t.students[0].name : '—'}</b>
                                    <small>{t.students[0] ? pct(t.students[0].score) : ''}</small>
                                </button>
                            ))}
                        </div>
                        <h4 className="pa-h4"><Trophy size={14} /> Top performers · {top.label}</h4>
                        {top.students.length === 0 ? (
                            <p className="pa-empty">No marks recorded for {top.label} yet.</p>
                        ) : (
                            <ol className="pa-rank-list">
                                {top.students.map((x, i) => (
                                    <li key={x.studentId}>
                                        <span className={`pa-rk ${medal(i + 1)}`}>{i + 1}</span>
                                        <button className="pa-name" onClick={() => onProfile(x.studentId)}>
                                            <span className="pa-avatar">{initials(x.name)}</span>
                                            <span><b>{x.name}</b><small>{x.studentId}</small></span>
                                        </button>
                                        <div className="pa-rank-bar"><div className="pa-track"><i style={{ width: `${x.score}%` }} /></div></div>
                                        <b className="pa-rank-score">{pct(x.score)}</b>
                                    </li>
                                ))}
                            </ol>
                        )}
                    </>
                )}
            </section>
        </div>
    );
}
