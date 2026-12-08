import React, { useState } from 'react';
import { Link } from 'react-router-dom';
import { GraduationCap, UserPlus } from 'lucide-react';
import { api } from '../api/client';
import { ErrorBanner } from './ui/SharedUI';

export default function RegisterPage({ onAuthenticated }) {
  const [form, setForm] = useState({
    studentId: '',
    fullName: '',
    email: '',
    password: '',
    phone: '',
    batch: 'Batch 42',
    section: 'B2',
    department: 'Software Engineering',
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError('');
    if (!form.studentId.trim() || !form.fullName.trim() || !form.email.trim()) {
      setError('Student ID, Full Name, and Email are required.');
      return;
    }
    if (form.password.length < 6) {
      setError('Password must be at least 6 characters.');
      return;
    }
    setLoading(true);
    try {
      const res = await api.registerStudent(form);
      onAuthenticated(res);
    } catch (err) {
      setError(err.message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen bg-[#0b2926] flex items-center justify-center p-4">
      <div className="bg-white rounded-2xl shadow-2xl border border-slate-200 w-full max-w-lg p-7 space-y-5">
        <div className="flex items-center gap-3">
          <div className="w-11 h-11 rounded-xl bg-[#0b2926] flex items-center justify-center">
            <GraduationCap className="w-6 h-6 text-emerald-300" />
          </div>
          <div>
            <h1 className="text-xl font-bold text-slate-900">Student Self-Registration</h1>
            <p className="text-xs text-slate-500">Create your DIU Software Engineering Student Portal account</p>
          </div>
        </div>

        <ErrorBanner message={error} onDismiss={() => setError('')} />

        <form onSubmit={handleSubmit} className="grid grid-cols-1 sm:grid-cols-2 gap-3.5">
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Student ID *</label>
            <input
              required
              value={form.studentId}
              onChange={(e) => setForm({ ...form, studentId: e.target.value })}
              placeholder="e.g. 241-35-901"
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Full Name *</label>
            <input
              required
              value={form.fullName}
              onChange={(e) => setForm({ ...form, fullName: e.target.value })}
              placeholder="e.g. Nafisa Chowdhury"
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div className="sm:col-span-2">
            <label className="block text-xs font-bold text-slate-600 mb-1">DIU Email *</label>
            <input
              required
              type="email"
              value={form.email}
              onChange={(e) => setForm({ ...form, email: e.target.value })}
              placeholder="nafisa.901@diu.edu.bd"
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Password (min 6 chars) *</label>
            <input
              required
              type="password"
              value={form.password}
              onChange={(e) => setForm({ ...form, password: e.target.value })}
              placeholder="••••••"
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Phone</label>
            <input
              value={form.phone}
              onChange={(e) => setForm({ ...form, phone: e.target.value })}
              placeholder="+88017..."
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Batch</label>
            <input
              value={form.batch}
              onChange={(e) => setForm({ ...form, batch: e.target.value })}
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>
          <div>
            <label className="block text-xs font-bold text-slate-600 mb-1">Preferred Section</label>
            <input
              value={form.section}
              onChange={(e) => setForm({ ...form, section: e.target.value })}
              className="w-full px-3 py-2 text-sm rounded-xl border border-slate-200"
            />
          </div>

          <button
            type="submit"
            disabled={loading}
            className="sm:col-span-2 mt-2 py-2.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-sm font-semibold flex items-center justify-center gap-2 transition"
          >
            <UserPlus className="w-4 h-4 text-emerald-300" />
            {loading ? 'Registering...' : 'Register & Open Student Portal'}
          </button>
        </form>

        <div className="pt-2 border-t border-slate-100 text-xs text-center">
          <Link to="/login" className="font-semibold text-emerald-700 hover:text-emerald-900">
            ← Already have an account? Sign In
          </Link>
        </div>
      </div>
    </div>
  );
}
