import React, { useEffect, useState } from 'react';
import { BookPlus, ClipboardList, Mail, Shield, Users } from 'lucide-react';
import { api } from '../api/client';
import { ConfirmModal, DataTable, EmptyState, ErrorBanner, LoadingState } from './ui/SharedUI';

const ALL_ROLES = ['STUDENT', 'FACULTY', 'MENTOR', 'DEPT_ADMIN', 'SYS_ADMIN'];

export default function AdminDashboardView({ notify }) {
  const [subTab, setSubTab] = useState('students');
  const [students, setStudents] = useState([]);
  const [users, setUsers] = useState([]);
  const [sections, setSections] = useState([]);
  const [outbox, setOutbox] = useState([]);
  const [unassignedTickets, setUnassignedTickets] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  // Assign Student to Section Form
  const [assignForm, setAssignForm] = useState({
    studentId: '',
    sectionId: '',
  });
  const [assigning, setAssigning] = useState(false);

  // Role editor state
  const [roleDrafts, setRoleDrafts] = useState({});
  const [confirmRoleUser, setConfirmRoleUser] = useState(null);

  const loadAll = async () => {
    setLoading(true);
    setError('');
    try {
      const [sList, uList, secList, mailList, ticketList] = await Promise.all([
        api.getAdminStudents(),
        api.getAdminUsers(),
        api.getAdminSections(),
        api.getEmailOutbox(),
        api.getUnassignedTickets(),
      ]);
      setStudents(sList);
      setUsers(uList);
      setSections(secList);
      setOutbox(mailList);
      setUnassignedTickets(ticketList);

      const drafts = {};
      uList.forEach((u) => {
        drafts[u.id] = Array.from(u.roles || []);
      });
      setRoleDrafts(drafts);

      if (sList.length > 0 && !assignForm.studentId) {
        const newest = sList.find((s) => s.newlyRegistered) || sList[0];
        setAssignForm((p) => ({ ...p, studentId: String(newest.id) }));
      }
      if (secList.length > 0 && !assignForm.sectionId) {
        setAssignForm((p) => ({ ...p, sectionId: String(secList[0].id) }));
      }
    } catch (e) {
      setError(e.message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadAll();
  }, []);

  const assignTicket = async (ticketId, assigneeId) => {
    if (!assigneeId) return;
    try { await api.assignTicket(ticketId, Number(assigneeId)); await loadAll(); notify('Ticket assigned.'); }
    catch (e) { setError(e.message); notify(e.message, 'error'); }
  };

  const handleAssignSection = async (e) => {
    e.preventDefault();
    if (!assignForm.studentId || !assignForm.sectionId || assigning) return;
    setAssigning(true);
    setError('');
    try {
      const res = await api.assignStudentToSection({
        studentId: Number(assignForm.studentId),
        sectionId: Number(assignForm.sectionId),
      });
      await loadAll();
      notify(`Enrolled ${res.studentName} (${res.studentId}) into ${res.courseCode} Section ${res.sectionName}`);
    } catch (e) {
      setError(e.message);
      notify(e.message, 'error');
    } finally {
      setAssigning(false);
    }
  };

  const toggleRole = (userId, role) => {
    setRoleDrafts((prev) => {
      const curr = prev[userId] || [];
      const next = curr.includes(role) ? curr.filter((r) => r !== role) : [...curr, role];
      return { ...prev, [userId]: next };
    });
  };

  const confirmSaveRoles = async () => {
    if (!confirmRoleUser) return;
    const roles = roleDrafts[confirmRoleUser.id] || [];
    try {
      await api.updateUserRoles(confirmRoleUser.id, roles);
      setConfirmRoleUser(null);
      await loadAll();
      notify(`Updated roles for ${confirmRoleUser.username}`);
    } catch (e) {
      setError(e.message);
      notify(e.message, 'error');
    }
  };

  const studentColumns = [
    {
      key: 'studentId',
      header: 'Student ID',
      render: (r) => (
        <div className="flex items-center gap-2">
          <span className="font-mono text-xs font-bold text-slate-800">{r.studentId}</span>
          {r.newlyRegistered && (
            <span className="px-2 py-0.5 rounded-full bg-emerald-100 border border-emerald-300 text-emerald-800 text-[10px] font-bold uppercase">
              New
            </span>
          )}
        </div>
      ),
    },
    {
      key: 'fullName',
      header: 'Student Name',
      render: (r) => (
        <div>
          <div className="font-semibold text-xs text-slate-900">{r.fullName}</div>
          <div className="text-[11px] text-slate-400">{r.email}</div>
        </div>
      ),
    },
    { key: 'batch', header: 'Batch / Sec', render: (r) => <span className="text-xs text-slate-700">{r.batch} • {r.section}</span> },
    {
      key: 'enrollments',
      header: 'Enrolled Sections',
      render: (r) =>
        r.enrollments?.length > 0 ? (
          <div className="flex flex-wrap gap-1">
            {r.enrollments.map((e) => (
              <span key={e.enrollmentId} className="px-2 py-0.5 rounded-md bg-emerald-50 border border-emerald-200 text-emerald-800 text-[11px] font-semibold">
                {e.courseCode} ({e.sectionName})
              </span>
            ))}
          </div>
        ) : (
          <span className="text-[11px] text-amber-700 font-medium">Not assigned to a section yet</span>
        ),
    },
  ];

  if (loading) return <LoadingState message="Loading Admin Panel data from MySQL..." />;

  return (
    <div className="space-y-5">
      <ErrorBanner message={error} onDismiss={() => setError('')} />

      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 className="text-lg font-bold text-slate-900">Admin Panel Dashboard</h2>
          <p className="text-xs text-slate-500">Manage registered students, section enrollments, multi-role RBAC &amp; mail outbox</p>
        </div>

        <div className="inline-flex bg-white border border-slate-200 rounded-xl p-1 shadow-sm">
          {[
            ['students', 'Students & Section Enrollment', Users],
            ['tickets', `Unassigned Tickets (${unassignedTickets.length})`, ClipboardList],
            ['roles', 'User Roles (RBAC)', Shield],
            ['outbox', `Email Outbox (${outbox.length})`, Mail],
          ].map(([id, label, Icon]) => (
            <button
              key={id}
              onClick={() => setSubTab(id)}
              className={`px-3.5 py-2 rounded-lg text-xs font-semibold flex items-center gap-1.5 transition ${
                subTab === id ? 'bg-[#0b2926] text-white' : 'text-slate-600 hover:bg-slate-50'
              }`}
            >
              <Icon className="w-3.5 h-3.5" />
              {label}
            </button>
          ))}
        </div>
      </div>

      {subTab === 'students' && (
        <div className="space-y-5">
          {/* Assign Student to Section Form */}
          <form onSubmit={handleAssignSection} className="bg-white border border-emerald-200 rounded-2xl p-5 shadow-sm grid grid-cols-1 md:grid-cols-4 gap-3 items-end">
            <div className="md:col-span-2">
              <label className="block text-xs font-bold text-slate-700 mb-1">Select Student</label>
              <select
                value={assignForm.studentId}
                onChange={(e) => setAssignForm({ ...assignForm, studentId: e.target.value })}
                className="w-full px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
              >
                {students.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.newlyRegistered ? '[NEW] ' : ''}{s.studentId} — {s.fullName}
                  </option>
                ))}
              </select>
            </div>
            <div>
              <label className="block text-xs font-bold text-slate-700 mb-1">Target Course Section</label>
              <select
                value={assignForm.sectionId}
                onChange={(e) => setAssignForm({ ...assignForm, sectionId: e.target.value })}
                className="w-full px-3 py-2 text-xs font-semibold rounded-xl border border-slate-200 bg-slate-50"
              >
                {sections.map((sec) => (
                  <option key={sec.id} value={sec.id}>
                    {sec.course?.code} ({sec.sectionName}) — {sec.facultyName}
                  </option>
                ))}
              </select>
            </div>
            <button
              type="submit"
              disabled={assigning}
              className="inline-flex items-center justify-center gap-1.5 px-4 py-2.5 rounded-xl bg-[#0b2926] hover:bg-[#134e4a] disabled:opacity-50 text-white text-xs font-semibold transition"
            >
              <BookPlus className="w-4 h-4 text-emerald-300" />
              {assigning ? 'Enrolling...' : 'Assign Student to Section'}
            </button>
          </form>

          <DataTable
            columns={studentColumns}
            data={students}
            searchPlaceholder="Search by Student ID, name, or email..."
            searchKeys={['studentId', 'fullName', 'email', 'batch']}
          />
        </div>
      )}

      {subTab === 'tickets' && (
        <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
          <div className="px-5 py-4 border-b border-slate-100"><h3 className="font-bold">Unassigned Academic Requests</h3><p className="text-xs text-slate-500">Assign each request to a faculty member or academic mentor.</p></div>
          {unassignedTickets.length === 0 ? <EmptyState title="No unassigned tickets" subtitle="Requests without an available faculty or mentor appear here." /> : <div className="divide-y divide-slate-100">{unassignedTickets.map(t => <div key={t.id} className="p-4 flex flex-wrap items-center justify-between gap-3"><div><div className="font-mono text-xs font-bold text-emerald-800">{t.ticketCode} · {t.status}</div><div className="text-sm font-semibold">{t.subject}</div><div className="text-xs text-slate-500">{t.studentName} ({t.studentRegId}) · {t.courseCode || 'General'} · {t.category}</div></div><select defaultValue="" onChange={e => assignTicket(t.id, e.target.value)} className="px-3 py-2 text-xs border border-slate-200 rounded-xl"><option value="" disabled>Assign to staff...</option>{users.filter(u => (u.roles || []).some(r => ['FACULTY', 'MENTOR', 'DEPT_ADMIN', 'SYS_ADMIN'].includes(r))).map(u => <option key={u.id} value={u.id}>{u.fullName} ({u.activeRole})</option>)}</select></div>)}</div>}
        </div>
      )}

      {subTab === 'roles' && (
        <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-xs text-left">
              <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase">
                <tr>
                  <th className="px-4 py-3">User</th>
                  <th className="px-4 py-3">Active Role</th>
                  <th className="px-4 py-3">Assigned Roles</th>
                  <th className="px-4 py-3 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {users.map((u) => (
                  <tr key={u.id}>
                    <td className="px-4 py-3">
                      <div className="font-bold text-slate-900">{u.fullName}</div>
                      <div className="font-mono text-slate-400">{u.username} • {u.email}</div>
                    </td>
                    <td className="px-4 py-3">
                      <span className="px-2 py-0.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-800 font-bold">
                        {u.activeRole}
                      </span>
                    </td>
                    <td className="px-4 py-3">
                      <div className="flex flex-wrap gap-2">
                        {ALL_ROLES.map((r) => (
                          <label key={r} className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-700">
                            <input
                              type="checkbox"
                              checked={(roleDrafts[u.id] || []).includes(r)}
                              onChange={() => toggleRole(u.id, r)}
                            />
                            {r}
                          </label>
                        ))}
                      </div>
                    </td>
                    <td className="px-4 py-3 text-right">
                      <button
                        onClick={() => setConfirmRoleUser(u)}
                        className="px-3 py-1.5 rounded-xl bg-[#0b2926] text-white font-semibold"
                      >
                        Save Roles
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {subTab === 'outbox' && (
        outbox.length === 0 ? (
          <EmptyState title="Email outbox is empty" subtitle="Notifications queued by Acadex will appear here." />
        ) : (
          <div className="bg-white border border-slate-200 rounded-2xl shadow-sm overflow-hidden">
            <div className="overflow-x-auto">
              <table className="w-full text-xs text-left">
                <thead className="bg-slate-50 border-b border-slate-200 text-slate-500 uppercase">
                  <tr>
                    <th className="px-4 py-3">Recipient</th>
                    <th className="px-4 py-3">Subject</th>
                    <th className="px-4 py-3">Status</th>
                    <th className="px-4 py-3">Timestamp</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {outbox.map((m) => (
                    <tr key={m.id}>
                      <td className="px-4 py-3 font-mono text-slate-700">{m.recipientEmail}</td>
                      <td className="px-4 py-3 font-medium text-slate-900">{m.subject}</td>
                      <td className="px-4 py-3">
                        <span className="px-2 py-0.5 rounded bg-emerald-50 border border-emerald-200 text-emerald-800 font-bold">
                          {m.status}
                        </span>
                      </td>
                      <td className="px-4 py-3 text-slate-400">{m.createdAt ? new Date(m.createdAt).toLocaleString() : '—'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        )
      )}

      <ConfirmModal
        open={Boolean(confirmRoleUser)}
        title="Confirm Role Assignment"
        message={`Update roles for ${confirmRoleUser?.fullName} (${confirmRoleUser?.username}) to ${(roleDrafts[confirmRoleUser?.id] || []).join(', ')}?`}
        confirmLabel="Save Roles"
        onConfirm={confirmSaveRoles}
        onCancel={() => setConfirmRoleUser(null)}
      />
    </div>
  );
}
