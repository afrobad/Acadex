
const BASE = import.meta.env.VITE_API_BASE_URL || '/api';

export async function apiRequest(path, options = {}) {
    const token = sessionStorage.getItem('acadex_access_token');
    const isForm = options.body instanceof FormData;

    const headers = {
        ...(options.body && !isForm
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
        throw new Error(
            typeof data === 'object'
                ? (data.message || data.error || `HTTP ${res.status}`)
                : (data || `HTTP ${res.status}`)
        );
    }

    return data;
}

export async function downloadFile(path, filename) {
    const token = sessionStorage.getItem('acadex_access_token');
    const response = await fetch(`${BASE}${path}`, {
        headers: token ? { Authorization: `Bearer ${token}` } : {}
    });
    if (!response.ok) throw new Error(`Download failed (HTTP ${response.status})`);
    const url = URL.createObjectURL(await response.blob());
    const link = document.createElement('a');
    link.href = url;
    link.download = filename;
    link.click();
    URL.revokeObjectURL(url);
}
