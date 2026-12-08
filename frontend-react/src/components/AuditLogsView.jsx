import React, { useEffect, useState } from 'react';
import { Search, ShieldCheck } from 'lucide-react';
import { api } from '../api/client';

export default function AuditLogsView({ notify }) {
  const [logs, setLogs] = useState([]);
  const [search, setSearch] = useState('');

  useEffect(() => {
    api.getAuditLogs().then(setLogs).catch((e) => notify(e.message, 'error'));
  }, []);

  const filtered = logs.filter((l) => {
    if (!search.trim()) return true;
    const q = search.trim().toLowerCase();
    return (
      l.actionType?.toLowerCase().includes(q) ||
      l.entityType?.toLowerCase().includes(q) ||
      l.entityId?.toLowerCase().includes(q) ||
      l.actor?.toLowerCase().includes(q) ||
      l.description?.toLowerCase().includes(q)
    );
  });

  return (
    <div className="space-y-5">
      <div className="bg-white border border-slate-200 rounded-2xl p-5 shadow-sm flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-bold text-slate-900 flex items-center gap-2">
            <ShieldCheck className="w-5 h-5 text-emerald-700" />
            NFR-08 Immutable Audit Logs
          </h2>
          <p className="text-xs text-slate-500">Timestamped MySQL trail of all gradebook, ticket, task, AI, and letter mutations</p>
        </div>
        <div className="relative">
          <Search className="w-4 h-4 text-slate-400 absolute left-3 top-2.5" />
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Filter audit logs..."
            className="pl-9 pr-3 py-2 text-xs rounded-xl border border-slate-200 w-64"
          />
        </div>
      </div>

      <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
        <div className="overflow-x-auto">
          <table className="w-full text-xs text-left">
            <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase">
              <tr>
                <th className="px-4 py-3">Timestamp</th>
                <th className="px-4 py-3">Actor</th>
                <th className="px-3 py-3">Action</th>
                <th className="px-3 py-3">Entity</th>
                <th className="px-4 py-3">Description</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {filtered.map((a) => (
                <tr key={a.id} className="hover:bg-slate-50/70">
                  <td className="px-4 py-3 font-mono text-slate-500 whitespace-nowrap">
                    {a.createdAt ? new Date(a.createdAt).toLocaleString() : '—'}
                  </td>
                  <td className="px-4 py-3 font-semibold text-slate-800">{a.actor}</td>
                  <td className="px-3 py-3">
                    <span className="px-2 py-0.5 rounded bg-emerald-50 border border-emerald-200 text-emerald-800 font-bold">
                      {a.actionType}
                    </span>
                  </td>
                  <td className="px-3 py-3 font-mono text-slate-600">{a.entityType} ({a.entityId})</td>
                  <td className="px-4 py-3 text-slate-700">{a.description}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </div>
  );
}
