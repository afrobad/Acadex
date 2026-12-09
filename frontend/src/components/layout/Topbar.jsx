
import { Bell, Search } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';

export default function Topbar({ title, subtitle }) {
    const { faculty } = useAuth();
    const displayName = faculty?.fullName || 'Faculty preview';
    const displayRole = faculty?.role || 'Interactive demo';

    const initials = displayName
        .split(' ')
        .map((x) => x[0])
        .slice(0, 2)
        .join('')
        .toUpperCase();

    return (
        <header className="topbar">
            <div>
                <h1>{title}</h1>
                <p>{subtitle}</p>
            </div>

            <div className="top-actions">
                <Search />
                <Bell />

                <div className="avatar">
                    {initials}
                </div>

                <div>
                    <b>{displayName}</b>
                    <small>{displayRole}</small>
                </div>
            </div>
        </header>
    );
}
