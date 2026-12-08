import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { GraduationCap, LogIn, ShieldCheck } from 'lucide-react';
import { api } from '../api/client';
import { ErrorBanner } from './ui/SharedUI';

const DEMO_ACCOUNTS = [
  { label: 'Rahat Uddin Azad (Faculty)', username: 'rahat.azad', password: 'acadex123', role: 'FACULTY' },
  { label: 'Dept Admin (Admin Panel)', username: 'dept.admin', password: 'acadex123', role: 'DEPT_ADMIN' },
  { label: 'Aporajita (Student Portal)', username: '241-35-459', password: 'acadex123', role: 'STUDENT' },
];

export default function LoginPage({ onAuthenticated }) {
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [role, setRole] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    if (!username.trim() || !password.trim()) {
      setError('Username / Student ID and password are required.');
      return;
    }
    setLoading(true);
    try {
      const payload = { username: username.trim(), password };
      if (role) payload.role = role;
      const res = await api.login(payload);
      onAuthenticated(res);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0b2926] flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-2xl border border-slate-200 w-full max-w-md p-7 space-y-6">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-xl bg-[#0b2926] flex items-center justify-center">
            <GraduationCap className="w-6 h-6 text-emerald-300" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-slate-900">Acadex Academic Hub</h1>
            <p className="text-xs text-slate-500">Daffodil International University • Dept. of SWE</p>
          </div>
        </div>

        <ErrorBanner message={error} onDismiss={() => setError('')} />

        <form onSubmit={handleSubmit} className="space-y-4">
          <div>
            <label className="block text-xs font-bold uppercase tracking-wider text-slate-600 mb-1">
              Username / Student ID / Email
            </label>
            <input
              value={username}
              onChange={(e) => setUsername(e.target.value)}
              placeholder="e.g. rahat.azad, dept.admin, or 241-35-459"
              className="w-full px-3.5 py-2.5 text-sm rounded-xl border border-slate-200 focus:outline-none focus:ring-2 focus:ring-emerald-500/30"
            />
          </div>

          <div>
            <label className="block text-xs font-bold uppercase tracking-wider text-slate-600 mb-1">
              Password
            </label>
            <input
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              placeholder="Enter your password"
              className="w-full px-3.5 py-2.5 text-sm rounded-xl border border-slate-200 focus:outline-none focus:ring-2 focus:ring-emerald-500/30"
            />
          </div>

          <div>
            <label className="block text-xs font-bold uppercase tracking-wider text-slate-600 mb-1">
              Login As Role (Optional for Multi-Role)
            </label>
            <select
              value={role}
              onChange={(e) => setRole(e.target.value)}
              className="w-full px-3.5 py-2.5 text-sm rounded-xl border border-slate-200 bg-slate-50"
            >
              <option value="">Default Active Role</option>
              <option value="FACULTY">FACULTY</option>
              <option value="MENTOR">MENTOR</option>
              <option value="DEPT_ADMIN">DEPT_ADMIN</option>
              <option value="SYS_ADMIN">SYS_ADMIN</option>
              <option value="STUDENT">STUDENT</option>
            </select>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="w-full py-2.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-sm font-semibold flex items-center justify-center gap-2 transition"
          >
            <LogIn className="w-4 h-4 text-emerald-300" />
            {loading ? 'Signing in...' : 'Sign In to Acadex'}
          </button>
        </form>

        <div className="pt-2 border-t border-slate-100 space-y-2">
          <div className="text-[11px] font-bold uppercase tracking-wider text-slate-400">Quick Synthetic Demo Accounts</div>
          <div className="flex flex-wrap gap-1.5">
            {DEMO_ACCOUNTS.map((d) => (
              <button
                key={d.label}
                type="button"
                onClick={() => {
                  setUsername(d.username);
                  setPassword(d.password);
                  setRole(d.role);
                }}
                className="text-[11px] px-2.5 py-1 rounded-lg bg-emerald-50 border border-emerald-200 text-emerald-800 hover:bg-emerald-100 font-medium"
              >
                {d.label}
              </button>
            ))}
          </div>
        </div>

        <div className="flex items-center justify-between pt-2 border-t border-slate-100 text-xs">
          <Link to="/register" className="font-semibold text-emerald-700 hover:text-emerald-900">
            New Student? Self-Register →
          </Link>
          <Link to="/verify" className="inline-flex items-center gap-1 text-slate-500 hover:text-slate-800">
            <ShieldCheck className="w-3.5 h-3.5" /> Verify Letter
          </Link>
        </div>
      </div>
    </div>
  );
}
