// Shared booking logic: validation, record shape and CSV export.
// Kept free of Netlify imports so it can be tested with plain Node.

export const LINEUPS = ['Solo (1 piece, acoustic)', 'Duo (2 piece)', 'Three-piece', 'Full band', ''];

const MAX = { name: 80, type: 60, date: 10, city: 120, msg: 1500, lineup: 40, contact: 80 };

const clean = (v, max) => String(v ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, max);

/**
 * Validate an enquiry posted by the website form.
 * Returns { ok: true, record } or { ok: false, status, error }.
 */
export function validateBooking(body, now = new Date()) {
  if (!body || typeof body !== 'object') return { ok: false, status: 400, error: 'Expected a JSON object' };
  // honeypot: real people never fill the hidden "website" field
  if (clean(body.website, 200)) return { ok: false, status: 202, error: 'ignored' };

  const record = {
    name: clean(body.name, MAX.name),
    lineup: clean(body.lineup, MAX.lineup),
    type: clean(body.type, MAX.type),
    date: clean(body.date, MAX.date),
    city: clean(body.city, MAX.city),
    msg: clean(body.msg, MAX.msg),
    contact: clean(body.contact, MAX.contact),
  };
  if (!record.name) return { ok: false, status: 400, error: 'Name is required' };
  if (record.date && !/^\d{4}-\d{2}-\d{2}$/.test(record.date)) return { ok: false, status: 400, error: 'Date must be YYYY-MM-DD' };
  if (!LINEUPS.includes(record.lineup)) record.lineup = '';

  const id = now.toISOString().replace(/[-:.TZ]/g, '').slice(0, 14) + '-' + Math.random().toString(36).slice(2, 8);
  return {
    ok: true,
    record: { id, receivedAt: now.toISOString(), source: 'website', status: 'new', ...record },
  };
}

export const CSV_COLUMNS = ['id', 'receivedAt', 'status', 'source', 'name', 'lineup', 'type', 'date', 'city', 'contact', 'msg'];

const csvCell = (v) => {
  let s = String(v ?? '');
  // stop spreadsheet formula injection when the file is opened in Excel
  if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
  return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
};

/** Bookings (newest first) as CSV with a BOM so Excel reads the text as UTF-8. */
export function toCsv(records) {
  const rows = [...records].sort((a, b) => String(b.receivedAt).localeCompare(String(a.receivedAt)));
  const lines = [CSV_COLUMNS.join(',')].concat(rows.map((r) => CSV_COLUMNS.map((c) => csvCell(r[c])).join(',')));
  return '﻿' + lines.join('\r\n') + '\r\n';
}

/** Constant-time-ish comparison for the admin token. */
export function tokenMatches(given, expected) {
  if (!expected || typeof given !== 'string' || given.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < given.length; i++) diff |= given.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0;
}
