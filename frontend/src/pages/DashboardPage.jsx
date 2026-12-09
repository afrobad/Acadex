import { useEffect, useState } from 'react';
import { Activity, ArrowUpRight, BookOpenCheck, GraduationCap, Users } from 'lucide-react';
import { Link } from 'react-router-dom';

import StatCard from '../components/common/StatCard';
import { apiRequest } from '../services/api';
import { SEMESTER, YEAR } from '../components/performance/perfCommon';

export default function DashboardPage() {
    const [summary, setSummary] = useState(null);
    const [error, setError] = useState('');

    useEffect(() => {
        let mounted = true;

        apiRequest(`/faculty/performance/dashboard/summary?academicYear=${YEAR}&semester=${SEMESTER}`)
            .then((data) => {
                if (mounted) setSummary(data);
            })
            .catch((requestError) => {
                if (mounted) setError(requestError.message);
            });

        return () => {
            mounted = false;
        };
    }, []);

    const value = (count) => (summary ? count : '—');
    const tasks = summary
        ? [
            {
                title: 'Review current-term enrollment records',
                detail: `${summary.currentEnrollments} records across ${summary.academicSections} assigned sections`,
                to: '/registration'
            },
            {
                title: 'Follow up with students who may need support',
                detail: `${summary.studentsAtRisk} students flagged by attendance or assessment results`,
                to: '/performance'
            },
            {
                title: 'Prepare assessment marking templates',
                detail: 'Create a consistent assessment rubric',
                to: '/early-warnings/assessment-template-generator'
            }
        ]
        : [];

    return (
        <>
            <section className="welcome">
                <small>FACULTY WORKSPACE</small>
                <h2>Welcome to Acadex</h2>
                <p>
                    {summary
                        ? `Your academic operations for ${summary.term}.`
                        : 'Your academic operations, organized in one place.'}
                </p>
            </section>

            <div className="stats">
                <StatCard
                    label="Students monitored"
                    value={value(summary?.studentsMonitored)}
                    detail="Unique students in your assigned sections"
                    icon={Users}
                />
                <StatCard
                    label="Current enrollments"
                    value={value(summary?.currentEnrollments)}
                    detail="Enrolled course records in your sections"
                    icon={BookOpenCheck}
                />
                <StatCard
                    label="Students at risk"
                    value={value(summary?.studentsAtRisk)}
                    detail="Unique students flagged for follow-up"
                    icon={Activity}
                />
                <StatCard
                    label="Academic sections"
                    value={value(summary?.academicSections)}
                    detail="Sections assigned to you this term"
                    icon={GraduationCap}
                />
            </div>

            {error && (
                <p className="error" role="alert">
                    Could not load dashboard records: {error}
                </p>
            )}

            <section className="panel">
                <h3>Suggested faculty workflow</h3>
                <p className="muted">
                    Based on your current-term assigned sections and academic records
                </p>
                {summary ? tasks.map((task, index) => (
                    <Link className="task task-link" key={task.title} to={task.to}>
                        <b>0{index + 1}</b>
                        <div>
                            <strong>{task.title}</strong>
                            <small>{task.detail}</small>
                        </div>
                        <ArrowUpRight size={16} aria-hidden="true" />
                    </Link>
                )) : (
                    <p className="empty">
                        {error
                            ? 'Dashboard tasks are unavailable until the academic records load.'
                            : 'Loading your faculty records…'}
                    </p>
                )}
            </section>

            <p className="muted">
                Registration totals show enrolled course records; the current backend does not track a separate pending-approval queue.
            </p>
        </>
    );
}