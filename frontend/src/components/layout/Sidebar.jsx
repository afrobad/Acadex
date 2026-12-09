
import { NavLink } from 'react-router-dom';

import {
    GraduationCap,
    LayoutDashboard,
    BookOpenCheck,
    Activity,
    ShieldAlert,
    BrainCircuit,
    LogOut,
    FileUp,
    ClipboardList,
    CalendarClock
} from 'lucide-react';

import { useAuth } from '../../context/AuthContext';

const links = [
    { to: '/dashboard', label: 'Dashboard', Icon: LayoutDashboard },
    { to: '/registration', label: 'Course Registration', Icon: BookOpenCheck },
    { to: '/performance', label: 'Performance Analysis', Icon: Activity },
    { to: '/early-warnings', label: 'Early Warnings', Icon: ShieldAlert },
    { to: '/early-warnings/auto-upload-marks', label: 'Auto Upload Marks', Icon: FileUp },
    {
        to: '/early-warnings/assessment-template-generator',
        label: 'Assessment Marking Template Generator',
        Icon: ClipboardList
    },
    { to: '/early-warnings/makeup-request', label: 'Makeup Request', Icon: CalendarClock },
    { to: '/ai-advisor', label: 'AI Academic Advisor', Icon: BrainCircuit }
];

export default function Sidebar() {
    const { signOut } = useAuth();

    return (
        <aside className="sidebar">

            <div className="logo">
                <GraduationCap />
                acadex<span>.</span>
            </div>

            <small>WORKSPACE</small>

            <nav>
                {links.map(({ to, label, Icon }) => (
                    <NavLink key={to} to={to} end>
                        <Icon size={18} />
                        {label}
                    </NavLink>
                ))}
            </nav>

            <button className="logout" onClick={signOut}>
                <LogOut size={17} />
                Sign out
            </button>

        </aside>
    );
}
