export const YEAR = '2026';
export const SEMESTER = 'Fall';

export const LEVELS = {
    URGENT_REVIEW: { label: 'Urgent review', cls: 'urgent', order: 0 },
    MONITOR: { label: 'Monitor', cls: 'monitor', order: 1 },
    NO_DATA: { label: 'No data', cls: 'nodata', order: 2 },
    ON_TRACK: { label: 'On track', cls: 'ontrack', order: 3 }
};

export const pct = (v) => (v == null ? '—' : `${Math.round(Number(v))}%`);
export const pct1 = (v) => (v == null ? '—' : `${Number(v).toFixed(1)}%`);

export const initials = (name) =>
    (name || '?').split(' ').map((w) => w[0]).slice(0, 2).join('').toUpperCase();

/** Alert / watch colouring for a score. */
export function scoreClass(key, v) {
    if (v == null) return '';
    const att = key === 'attendance';
    if (v < (att ? 60 : 45)) return 'pa-low';
    if (v < (att ? 70 : 60)) return 'pa-watch';
    return '';
}

/** Theory sections are A..J, lab sections A1..J2. */
export function sectionSort(a, b) {
    return a.localeCompare(b, undefined, { numeric: true });
}
