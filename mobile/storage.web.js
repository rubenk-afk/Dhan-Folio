const key = 'dhan-folio-lesson-v1';
export function read() { return JSON.parse(localStorage.getItem(key) || 'null'); }
export function store(value) { localStorage.setItem(key, JSON.stringify(value)); }
