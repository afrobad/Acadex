import { useCallback, useEffect, useRef, useState } from 'react';
import { AlertCircle, CheckCircle2, Search } from 'lucide-react';

import { apiRequest } from '../services/api';

import StudentOverview from '../components/registration/StudentOverview';
import CourseOfferedTab from '../components/registration/CourseOfferedTab';
import AcademicHistoryTab from '../components/registration/AcademicHistoryTab';
import CreditProgressTab from '../components/registration/CreditProgressTab';

import '../styles/courseRegistration.css';

const TABS = ['Course Offered', 'Academic History', 'Credit Progress'];

export default function RegistrationPage() {

    const [searchInput, setSearchInput] = useState('');
    const [data, setData] = useState(null);
    const [busy, setBusy] = useState(false);
    const [activeTab, setActiveTab] = useState(TABS[0]);
    const [toastMessage, setToastMessage] = useState(null);

    const timer = useRef(null);
    useEffect(() => () => clearTimeout(timer.current), []);

    const toast = useCallback((text, type = 'success') => {
        setToastMessage({ text, type });
        clearTimeout(timer.current);
        timer.current = setTimeout(() => setToastMessage(null), 3800);
    }, []);

    async function handleFind(e) {
        e.preventDefault();

        const id = searchInput.trim();
        if (!id) {
            toast('Enter a student ID first.', 'warning');
            return;
        }

        setBusy(true);
        try {
            const response = await apiRequest(
                `/faculty/course-registration/students/${encodeURIComponent(id)}`
                + '?academicYear=2026&semester=Fall'
            );
            setData(response);
            setActiveTab(TABS[0]);
            toast(`Loaded academic profile for ${response.student.fullName} (${response.student.studentId})`);
        } catch (x) {
            toast(x.message || 'Could not load student.', 'warning');
        } finally {
            setBusy(false);
        }
    }

    return (
        <div className="cr-root font-sans text-[#f3f4f6] space-y-5">

            {toastMessage && (
                <div
                    className={`fixed bottom-5 right-5 z-50 flex items-center gap-3 px-4 py-3 rounded-xl border shadow-2xl max-w-md transition-all ${
                        toastMessage.type === 'warning'
                            ? 'bg-[#2a1c1d] border-[#f87171]/40 text-[#fca5a5]'
                            : 'bg-[#192b22] border-[#4ade80]/40 text-[#86efac]'
                    }`}
                >
                    {toastMessage.type === 'warning' ? (
                        <AlertCircle className="w-4 h-4 shrink-0 text-[#f87171]" />
                    ) : (
                        <CheckCircle2 className="w-4 h-4 shrink-0 text-[#4ade80]" />
                    )}
                    <span className="text-sm font-medium">{toastMessage.text}</span>
                </div>
            )}

            <form
                onSubmit={handleFind}
                className="bg-[#161B26] border border-[#262E3F] rounded-xl p-2.5 pl-4 flex items-center justify-between gap-3"
            >
                <div className="flex items-center gap-3 flex-1">
                    <Search className="w-4 h-4 text-slate-500 shrink-0" />
                    <input
                        type="text"
                        value={searchInput}
                        onChange={(e) => setSearchInput(e.target.value)}
                        placeholder="Student ID, e.g. 241-35-102"
                        className="w-full bg-transparent text-sm text-white placeholder-slate-400 focus:outline-none"
                    />
                </div>
                <button
                    type="submit"
                    disabled={busy}
                    className="bg-[#2563EB] hover:bg-blue-500 disabled:opacity-60 text-white text-sm font-medium px-5 py-2 rounded-lg transition-colors shrink-0"
                >
                    {busy ? 'Finding…' : 'Find'}
                </button>
            </form>

            {!data && (
                <div className="bg-[#161B26] border border-[#262E3F] rounded-xl p-8 text-center text-sm text-slate-400">
                    Enter a student ID to view their academic profile.
                </div>
            )}

            {data && (
                <>
                    <StudentOverview student={data.student} summary={data.summary} />

                    <div className="bg-[#161B26] border border-[#262E3F] rounded-xl overflow-visible">
                        <div className="flex items-center justify-between px-6 border-b border-[#262E3F] overflow-x-auto">
                            <div className="flex items-center gap-6">
                                {TABS.map((tab) => (
                                    <button
                                        key={tab}
                                        type="button"
                                        onClick={() => setActiveTab(tab)}
                                        className={`py-4 text-sm font-medium border-b-2 transition-colors whitespace-nowrap ${
                                            activeTab === tab
                                                ? 'border-[#2563EB] text-white'
                                                : 'border-transparent text-slate-400 hover:text-slate-200'
                                        }`}
                                    >
                                        {tab}
                                    </button>
                                ))}
                            </div>
                        </div>

                        {/* Tabs stay mounted (only hidden) so staged courses survive tab switches. */}
                        <div hidden={activeTab !== TABS[0]}>
                            <CourseOfferedTab
                                key={data.student.studentId}
                                data={data}
                                onSaved={setData}
                                toast={toast}
                            />
                        </div>

                        <div hidden={activeTab !== TABS[1]}>
                            <AcademicHistoryTab
                                courses={data.courses}
                                history={data.academicHistory}
                                enrollment={data.enrollment}
                                term={data.summary.currentTerm}
                            />
                        </div>

                        <div hidden={activeTab !== TABS[2]}>
                            <CreditProgressTab
                                summary={data.summary}
                                courses={data.courses}
                                enrollment={data.enrollment}
                                term={data.summary.currentTerm}
                            />
                        </div>
                    </div>
                </>
            )}
        </div>
    );
}
