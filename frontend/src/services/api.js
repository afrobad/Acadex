
const configuredBase = import.meta.env.VITE_API_BASE_URL?.trim();
const BASE = (configuredBase || (import.meta.env.DEV ? '/api' : '')).replace(/\/+$/, '');

export async function apiRequest(path, options = {}) {
    if (!BASE) {
        throw new Error('API is not configured. Set VITE_API_BASE_URL to your deployed backend URL.');
    }

    const token = sessionStorage.getItem('acadex_access_token');

    const headers = {
        ...(options.body
            ? { 'Content-Type': 'application/json' }
            : {}),
        ...(token
            ? { Authorization: `Bearer ${token}` }
            : {}),
        ...options.headers
    };

    const res = await fetch(`${BASE}${path}`, {
        ...options,
        headers
    });

    const type = res.headers.get('content-type') || '';

    const data = type.includes('application/json')
        ? await res.json()
        : await res.text();

    if (!res.ok) {
        const message = typeof data === 'object'
            ? (data.message || data.error || `HTTP ${res.status}`)
            : (data || `HTTP ${res.status}`);
        throw new Error(
            res.status === 401 ? `HTTP 401: ${message}` : message
        );
    }

    return data;
}
