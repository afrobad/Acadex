const API_BASE = '/api';

export function getAuthToken() {
  return localStorage.getItem('acadex_token');
}

export function setAuthToken(token) {
  if (token) localStorage.setItem('acadex_token', token);
  else localStorage.removeItem('acadex_token');
}

async function request(path, options = {}) {
  const token = getAuthToken();
  const res = await fetch(`${API_BASE}${path}`, {
    headers: {
      ...(options.body instanceof FormData ? {} : { 'Content-Type': 'application/json' }),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...options.headers,
    },
    ...options,
  });

  if (!res.ok) {
    let message = `Request failed (${res.status})`;
    try {
      const err = await res.json();
      if (err?.error?.message) message = err.error.message;
      else if (err?.message) message = err.message;
    } catch {
      // ignore non-json error
    }
    throw new Error(message);
  }

  if (res.status === 204) return null;
  const contentType = res.headers.get('content-type') || '';
  if (contentType.includes('application/json')) {
    return res.json();
  }
  return res.text();
}

export async function downloadFile(path, fallbackName) {
  const token = getAuthToken();
  const res = await fetch(`${API_BASE}${path}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {},
  });
  if (!res.ok) {
    let message = `Download failed (${res.status})`;
    try {
      const err = await res.json();
      if (err?.error?.message) message = err.error.message;
      else if (err?.message) message = err.message;
    } catch {
      // ignore
    }
    throw new Error(message);
  }
  const blob = await res.blob();
  const disposition = res.headers.get('content-disposition') || '';
  const match = disposition.match(/filename="?([^"]+)"?/);
  const filename = match ? match[1] : fallbackName;

  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

export const api = {
  // Authentication & Multi-Role Switching
  login: (data) => request('/auth/login', { method: 'POST', body: JSON.stringify(data) }),
  registerStudent: (data) => request('/auth/register', { method: 'POST', body: JSON.stringify(data) }),
  switchRole: (role) => request('/auth/switch-role', { method: 'POST', body: JSON.stringify({ role }) }),
  logout: () => request('/auth/logout', { method: 'POST' }),
  me: () => request('/auth/me'),

  // Admin Panel
  getAdminStudents: (q = '') => request(`/admin/students${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  getAdminUsers: () => request('/admin/users'),
  updateUserRoles: (id, roles) =>
    request(`/admin/users/${id}/roles`, { method: 'PATCH', body: JSON.stringify({ roles }) }),
  getAdminSections: () => request('/admin/sections'),
  assignStudentToSection: (data) =>
    request('/admin/sections/assign', { method: 'POST', body: JSON.stringify(data) }),
  getEmailOutbox: () => request('/admin/email-outbox'),

  // Student Portal
  getStudentDashboard: () => request('/student/dashboard'),

  // Workspace & Directories
  getSummary: () => request('/workspace/summary'),
  getCourses: () => request('/courses'),
  getCoursePlan: (code) => request(`/courses/${encodeURIComponent(code)}/plan`),
  saveCoursePlan: (code, data) =>
    request(`/courses/${encodeURIComponent(code)}/plan`, { method: 'POST', body: JSON.stringify(data) }),
  getStudents: (q = '') => request(`/students${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  getAuditLogs: () => request('/audit-logs'),

  // FR-04 Centralized Assessment, Multi-Format Preview/Confirm & Exports
  getMarks: (courseCode) =>
    request(`/marks${courseCode ? `?courseCode=${encodeURIComponent(courseCode)}` : ''}`),
  getMarksEntry: ({ sectionId, courseCode, assessmentType } = {}) => {
    const params = new URLSearchParams();
    if (sectionId) params.set('sectionId', sectionId);
    if (courseCode) params.set('courseCode', courseCode);
    if (assessmentType && assessmentType !== 'ALL') params.set('assessmentType', assessmentType);
    const qs = params.toString();
    return request(`/marks/entry${qs ? `?${qs}` : ''}`);
  },
  saveMarksEntry: (data) => request('/marks/entry', { method: 'POST', body: JSON.stringify(data) }),
  saveMark: (data) => request('/marks', { method: 'POST', body: JSON.stringify(data) }),
  previewMarksUpload: ({ sectionId, courseCode, assessmentType, file, ocrHint } = {}) => {
    const fd = new FormData();
    fd.append('file', file);
    if (sectionId) fd.append('sectionId', String(sectionId));
    if (courseCode) fd.append('courseCode', courseCode);
    if (assessmentType) fd.append('assessmentType', assessmentType);
    if (ocrHint && ocrHint.trim()) fd.append('ocrHint', ocrHint.trim());
    return request('/marks/upload-preview', { method: 'POST', body: fd });
  },
  confirmMarksSave: (data) => request('/marks/confirm-save', { method: 'POST', body: JSON.stringify(data) }),
  autoUploadMarks: (courseCode, file) => {
    const fd = new FormData();
    fd.append('file', file);
    return request(`/marks/auto-upload?courseCode=${encodeURIComponent(courseCode)}`, {
      method: 'POST',
      body: fd,
    });
  },
  ocrParseMarks: (courseCode, ocrText) =>
    request('/marks/ocr-parse', { method: 'POST', body: JSON.stringify({ courseCode, ocrText }) }),
  exportMarksXlsx: (courseCode, sectionId) => {
    const qs = sectionId ? `sectionId=${encodeURIComponent(sectionId)}` : `courseCode=${encodeURIComponent(courseCode)}`;
    return downloadFile(`/marks/export/xlsx?${qs}`, `${(courseCode || 'Section').replace(/\s+/g, '_')}_Marks.xlsx`);
  },
  exportMarksCsv: (courseCode, sectionId) => {
    const qs = sectionId ? `sectionId=${encodeURIComponent(sectionId)}` : `courseCode=${encodeURIComponent(courseCode)}`;
    return downloadFile(`/marks/export/csv?${qs}`, `${(courseCode || 'Section').replace(/\s+/g, '_')}_Marks.csv`);
  },
  exportMarksPdf: (courseCode) =>
    downloadFile(`/marks/export/pdf?courseCode=${encodeURIComponent(courseCode)}`, `${courseCode}_Marksheet.pdf`),

  // FR-05 Tickets & Counselling
  getTickets: ({ status = 'ALL', category = 'ALL', search = '', courseCode = '' } = {}) => {
    const params = new URLSearchParams();
    if (status && status !== 'ALL') params.set('status', status);
    if (category && category !== 'ALL') params.set('category', category);
    if (search.trim()) params.set('search', search.trim());
    if (courseCode && courseCode !== 'ALL') params.set('courseCode', courseCode);
    const qs = params.toString();
    return request(`/tickets${qs ? `?${qs}` : ''}`);
  },
  createTicket: (data) => request('/tickets', { method: 'POST', body: JSON.stringify(data) }),
  createTicketWithAttachment: (data, file) => {
    const fd = new FormData();
    Object.entries(data).forEach(([key, value]) => value != null && fd.append(key, String(value)));
    if (file) fd.append('file', file);
    return request('/tickets', { method: 'POST', body: fd });
  },
  createTicketFromAlert: (alertId) => request(`/tickets/from-alert/${alertId}`, { method: 'POST' }),
  patchTicket: (id, data) => request(`/tickets/${id}`, { method: 'PATCH', body: JSON.stringify(data) }),
  decideTicket: (id, data) => request(`/tickets/${id}/decision`, { method: 'PATCH', body: JSON.stringify(data) }),
  getUnassignedTickets: () => request('/tickets/unassigned'),
  assignTicket: (id, assigneeId) => request(`/tickets/${id}/assign`, { method: 'PATCH', body: JSON.stringify({ assigneeId }) }),
  getTicketAttachment: async (id) => {
    const token = getAuthToken();
    const res = await fetch(`${API_BASE}/tickets/${id}/attachment`, { headers: token ? { Authorization: `Bearer ${token}` } : {} });
    if (!res.ok) throw new Error(`Attachment unavailable (${res.status})`);
    return URL.createObjectURL(await res.blob());
  },
  generateTicketAiDraft: (id) => request(`/tickets/${id}/ai-draft`, { method: 'POST' }),
  getCounsellingAppointments: () => request('/counselling-appointments'),
  createCounsellingAppointment: (data) => request('/counselling', { method: 'POST', body: JSON.stringify(data) }),
  updateCounselling: (id, data) => request(`/counselling/${id}`, { method: 'PATCH', body: JSON.stringify(data) }),
  updateCounsellingAppointment: (id, data) =>
    request(`/counselling-appointments/${id}`, { method: 'PATCH', body: JSON.stringify(data) }),

  // FR-06 Tasks & Schedule
  getTasks: (opts = 'ALL') => {
    if (typeof opts === 'string') {
      return request(`/tasks?status=${encodeURIComponent(opts)}`);
    }
    const params = new URLSearchParams();
    if (opts?.status && opts.status !== 'ALL') params.set('status', opts.status);
    if (opts?.priority && opts.priority !== 'ALL') params.set('priority', opts.priority);
    if (opts?.overdue) params.set('overdue', 'true');
    const qs = params.toString();
    return request(`/tasks${qs ? `?${qs}` : ''}`);
  },
  getTasksSchedule: () => request('/tasks/schedule'),
  createTask: (data) => request('/tasks', { method: 'POST', body: JSON.stringify(data) }),
  patchTask: (id, data) => request(`/tasks/${id}`, { method: 'PATCH', body: JSON.stringify(data) }),
  deleteTask: (id) => request(`/tasks/${id}`, { method: 'DELETE' }),
  extractTasks: (payload) =>
    request('/tasks/extract', {
      method: 'POST',
      body: JSON.stringify(typeof payload === 'string' ? { text: payload } : payload),
    }),
  confirmTasks: (tasks, syncCalendar = true) =>
    request('/tasks/confirm', { method: 'POST', body: JSON.stringify({ tasks, syncCalendar }) }),
  confirmBatchTasks: (tasks) =>
    request('/tasks/confirm-batch', { method: 'POST', body: JSON.stringify(tasks) }),

  getSchedule: (day = 'ALL') => request(`/schedule?day=${encodeURIComponent(day)}`),
  getFreeSlots: (day) => request(`/schedule/free-slots?day=${encodeURIComponent(day)}`),
  createScheduleSlot: (data) => request('/schedule', { method: 'POST', body: JSON.stringify(data) }),
  deleteScheduleSlot: (id) => request(`/schedule/${id}`, { method: 'DELETE' }),

  // FR-07 Chat Sessions, Policy RAG & Templates
  getChatSessions: () => request('/chat/sessions'),
  createChatSession: (title, courseCode) =>
    request('/chat/sessions', { method: 'POST', body: JSON.stringify({ title, courseCode }) }),
  deleteChatSession: (id) => request(`/chat/sessions/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  getSessionMessages: (sessionId) =>
    request(`/chat/sessions/${encodeURIComponent(sessionId)}/messages`),
  sendChatMessage: ({ sessionId, courseCode, message }) =>
    request('/chat/send', { method: 'POST', body: JSON.stringify({ sessionId, courseCode, message }) }),
  confirmChatAction: (payload, sessionId) =>
    request('/chat/confirm', { method: 'POST', body: JSON.stringify({ payload, sessionId }) }),

  getPolicies: (q = '') => request(`/policies${q ? `?q=${encodeURIComponent(q)}` : ''}`),
  askPolicyRag: (question) => request('/policies/ask', { method: 'POST', body: JSON.stringify({ question }) }),
  uploadPolicyFile: (file, category = 'GENERAL', effectiveTerm = 'Fall 2026') => {
    const fd = new FormData();
    fd.append('file', file);
    fd.append('category', category);
    fd.append('effectiveTerm', effectiveTerm);
    return request('/policies/upload', { method: 'POST', body: fd });
  },

  getTemplates: (courseCode = '') =>
    request(`/templates${courseCode ? `?courseCode=${encodeURIComponent(courseCode)}` : ''}`),
  createTemplate: (data) => request('/templates', { method: 'POST', body: JSON.stringify(data) }),
  deleteTemplate: (id) => request(`/templates/${id}`, { method: 'DELETE' }),
  exportTemplateXlsx: (id) => downloadFile(`/templates/${id}/export/xlsx`, `Template_${id}.xlsx`),
  exportTemplatePdf: (id) => downloadFile(`/templates/${id}/export/pdf`, `Template_${id}.pdf`),

  // FR-07 AI Faculty Assistant & Rubric Workbook Generator
  runFacultyAssistant: (data) =>
    request('/ai/faculty-assistant', { method: 'POST', body: JSON.stringify(data) }),
  generateRubricDraft: (data) =>
    request('/rubrics/generate', { method: 'POST', body: JSON.stringify(data) }),
  getRubrics: () => request('/rubrics'),
  saveRubric: (data) => request('/rubrics', { method: 'POST', body: JSON.stringify(data) }),
  exportRubricXlsx: (id) => downloadFile(`/rubrics/${id}/export.xlsx`, `acadex-rubric-${id}.xlsx`),

  // FR-08 Recommendation Letters & Public Verifier
  getRecommendations: (status = 'ALL') =>
    request(`/recommendations${status && status !== 'ALL' ? `?status=${encodeURIComponent(status)}` : ''}`),
  draftRecommendation: (data) =>
    request('/recommendations/draft', { method: 'POST', body: JSON.stringify(data) }),
  createRecommendation: (data) => request('/recommendations', { method: 'POST', body: JSON.stringify(data) }),
  generateRecommendation: (data) =>
    request('/recommendations/generate', { method: 'POST', body: JSON.stringify(data) }),
  patchRecommendation: (id, data) =>
    request(`/recommendations/${id}`, { method: 'PATCH', body: JSON.stringify(data) }),
  approveRecommendation: (id, finalText) =>
    request(`/recommendations/${id}/approve`, { method: 'POST', body: JSON.stringify({ finalText }) }),
  verifyRecommendation: (code) => request(`/recommendations/verify/${encodeURIComponent(code)}`),
  exportRecommendationPdf: (id) =>
    downloadFile(`/recommendations/${id}/export?format=pdf`, `Recommendation_${id}.pdf`),
  exportRecommendationTxt: (id) =>
    downloadFile(`/recommendations/${id}/export?format=txt`, `Recommendation_${id}.txt`),

  // FR-03 Student Performance Tracker, Pre-Final Ranking & Early Warnings
  getAnalyticsSections: (semester = '') =>
    request(`/analytics/sections${semester ? `?semester=${encodeURIComponent(semester)}` : ''}`),
  getSectionAnalytics: (sectionId, studentQuery = '') =>
    request(`/analytics/sections/${sectionId}${studentQuery ? `?studentQuery=${encodeURIComponent(studentQuery)}` : ''}`),
  evaluateSectionAnalytics: (sectionId) =>
    request(`/analytics/sections/${sectionId}/evaluate`, { method: 'POST' }),
  sendAlertEmail: (alertId, message = '') =>
    request(`/analytics/alerts/${alertId}/send-email`, {
      method: 'POST',
      body: JSON.stringify(message ? { message } : {}),
    }),
  sendSectionWarnings: (sectionId) =>
    request(`/analytics/sections/${sectionId}/send-warnings`, { method: 'POST' }),
  sendStudentWarning: (sectionId, studentRegId, message = '') =>
    request(`/analytics/sections/${sectionId}/students/${encodeURIComponent(studentRegId)}/send-warning`, {
      method: 'POST',
      body: JSON.stringify(message ? { message } : {}),
    }),
  updateAlert: (alertId, data) =>
    request(`/analytics/alerts/${alertId}`, { method: 'PATCH', body: JSON.stringify(data) }),
  createTicketFromAlert: (alertId) =>
    request(`/tickets/from-alert/${alertId}`, { method: 'POST' }),
  getSectionOutbox: (sectionId) => request(`/analytics/sections/${sectionId}/outbox`),
  getMentorAdvisees: () => request('/analytics/mentor/advisees'),
  getStudentMyProgress: () => request('/analytics/student/my-progress'),
  exportAnalyticsXlsx: (sectionId) =>
    downloadFile(`/analytics/sections/${sectionId}/export/xlsx`, `Section_${sectionId}_Performance.xlsx`),
  exportAnalyticsPdf: (sectionId) =>
    downloadFile(`/analytics/sections/${sectionId}/export/pdf`, `Section_${sectionId}_Performance.pdf`),
};
