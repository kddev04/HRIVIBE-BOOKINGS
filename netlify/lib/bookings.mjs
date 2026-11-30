// Shared booking logic: validation, record shape and CSV export.
// Kept free of Netlify imports so it can be tested with plain Node.

export const LINEUPS = ['Solo (1 piece, acoustic)', 'Duo (2 piece)', 'Three-piece', 'Full band', ''];

// Where an enquiry came from. Matches the whiteboard: E-mail, WhatsApp, Instagram, Call.
// The public form can only ever create 'website' records; the others need the admin token.
export const SOURCES = ['website', 'email', 'whatsapp', 'instagram', 'call'];

// new -> replied (template sent) -> tentative (date on hold) -> confirmed -> done, or declined
export const STATUSES = ['new', 'replied', 'tentative', 'confirmed', 'done', 'declined'];

const MAX = {
  name: 80, type: 60, date: 10, time: 5, city: 120, venue: 160, msg: 1500, lineup: 40,
  contact: 80, attendees: 20, genre: 80, duration: 40, notes: 2000, budget: 60,
};
export const TEXT_FIELDS = ['name', 'lineup', 'type', 'date', 'time', 'city', 'venue', 'attendees', 'genre', 'duration', 'contact', 'msg', 'notes', 'budget'];

// Money, kept by the app only: agreed fee, what has come in, what the gig cost (band, travel, sound).
// Whole amounts as digit strings ("45000"), plus a currency code for international gigs.
export const MONEY_FIELDS = ['fee', 'received', 'costs'];
export const CURRENCIES = ['INR', 'AED', 'SGD', 'THB', 'MYR', 'USD', 'EUR', 'GBP'];

/** "45,000" / "45000.00" / " 45000 " -> "45000"; anything that isn't a plain amount -> "". */
export function cleanAmount(v) {
  const s = String(v ?? '').replace(/[,\s]/g, '');
  if (!/^\d{1,10}(\.\d{1,2})?$/.test(s)) return '';
  return String(Math.round(Number(s)));
}

function pickMoney(body) {
  const out = {};
  for (const f of MONEY_FIELDS) if (f in body) out[f] = cleanAmount(body[f]);
  if ('currency' in body) {
    const c = String(body.currency ?? '').trim().toUpperCase();
    out.currency = CURRENCIES.includes(c) ? c : '';
  }
  return out;
}

const clean = (v, max) => String(v ?? '').replace(/[\u0000-\u001f\u007f]/g, ' ').replace(/\s+/g, ' ').trim().slice(0, max);

/** Map loose line-up wording ("3 piece", "4 piece band", "solo") onto the four line-ups. */
export function normaliseLineup(v) {
  const s = clean(v, 60).toLowerCase();
  if (!s) return '';
  const exact = LINEUPS.find((l) => l && l.toLowerCase() === s);
  if (exact) return exact;
  if (/\b(4|four|full)\b/.test(s)) return LINEUPS[3];
  if (/\b(3|three|trio)\b/.test(s)) return LINEUPS[2];
  if (/\b(duo|2|two)\b/.test(s)) return LINEUPS[1];
  if (/\b(solo|1|one)\b/.test(s) || s.includes('acoustic')) return LINEUPS[0];
  return '';
}

function pickFields(body) {
  const out = {};
  for (const f of TEXT_FIELDS) if (f in body) out[f] = clean(body[f], MAX[f]);
  if ('lineup' in out) out.lineup = normaliseLineup(out.lineup);
  return out;
}

function checkFields(r) {
  if (r.date && !/^\d{4}-\d{2}-\d{2}$/.test(r.date)) return 'Date must be YYYY-MM-DD';
  if (r.time && !/^\d{2}:\d{2}$/.test(r.time)) return 'Time must be HH:MM';
  return '';
}

/**
 * Validate a new enquiry.
 * `trusted` is true only for requests carrying the admin token (the HRIVIBE app);
 * they may set the source, status, notes and their own id. The public website form may not.
 * Returns { ok: true, record } or { ok: false, status, error }.
 */
export function validateBooking(body, now = new Date(), { trusted = false } = {}) {
  if (!body || typeof body !== 'object') return { ok: false, status: 400, error: 'Expected a JSON object' };
  // honeypot: real people never fill the hidden "website" field
  if (clean(body.website, 200)) return { ok: false, status: 202, error: 'ignored' };

  const fields = pickFields(body);
  const record = Object.fromEntries(TEXT_FIELDS.map((f) => [f, fields[f] ?? '']));
  if (!trusted) record.notes = '';
  // only the app (with the admin token) may record money
  const money = trusted ? pickMoney(body) : {};
  for (const f of [...MONEY_FIELDS, 'currency']) record[f] = money[f] ?? '';
  if (!record.name) return { ok: false, status: 400, error: 'Name is required' };
  const bad = checkFields(record);
  if (bad) return { ok: false, status: 400, error: bad };

  const source = trusted && SOURCES.includes(body.source) ? body.source : 'website';
  const status = trusted && STATUSES.includes(body.status) ? body.status : 'new';
  // the app keeps its own id so a retried sync never creates a duplicate
  const ownId = trusted && /^[a-z0-9-]{6,40}$/i.test(String(body.id || '')) ? String(body.id) : '';
  const id = ownId || now.toISOString().replace(/[-:.TZ]/g, '').slice(0, 14) + '-' + Math.random().toString(36).slice(2, 8);
  return {
    ok: true,
    record: { id, receivedAt: now.toISOString(), updatedAt: now.toISOString(), source, status, ...record },
  };
}

/** Apply an edit from the app to a stored record. Returns { ok, record } or { ok: false, status, error }. */
export function applyUpdate(existing, body, now = new Date()) {
  if (!body || typeof body !== 'object') return { ok: false, status: 400, error: 'Expected a JSON object' };
  const next = { ...existing, ...pickFields(body), ...pickMoney(body) };
  if ('status' in body) {
    if (!STATUSES.includes(body.status)) return { ok: false, status: 400, error: 'Unknown status' };
    next.status = body.status;
  }
  if (!next.name) return { ok: false, status: 400, error: 'Name is required' };
  const bad = checkFields(next);
  if (bad) return { ok: false, status: 400, error: bad };
  next.updatedAt = now.toISOString();
  return { ok: true, record: next };
}

export const CSV_COLUMNS = ['id', 'receivedAt', 'status', 'source', 'name', 'contact', 'date', 'time', 'type', 'lineup', 'attendees', 'genre', 'venue', 'city', 'duration', 'currency', 'fee', 'received', 'costs', 'budget', 'msg', 'notes'];

const csvCell = (v) => {
  let s = String(v ?? '');
  // stop spreadsheet formula injection when the file is opened in Excel
  if (/^[=+\-@\t\r]/.test(s)) s = "'" + s;
  return /[",\n\r]/.test(s) ? '"' + s.replace(/"/g, '""') + '"' : s;
};

const newestFirst = (a, b) => String(b.receivedAt).localeCompare(String(a.receivedAt));
export const sortNewestFirst = (records) => [...records].sort(newestFirst);

/** Bookings (newest first) as CSV with a BOM so Excel reads the text as UTF-8. */
export function toCsv(records) {
  const rows = sortNewestFirst(records);
  const lines = [CSV_COLUMNS.join(',')].concat(rows.map((r) => CSV_COLUMNS.map((c) => csvCell(r[c])).join(',')));
  return '﻿' + lines.join('\r\n') + '\r\n';
}

/** Read the admin token from an Authorization: Bearer header or ?token=. */
export function tokenFrom(req) {
  const auth = req.headers.get('authorization') || '';
  if (auth.startsWith('Bearer ')) return auth.slice(7);
  return new URL(req.url).searchParams.get('token') || '';
}

/** Constant-time-ish comparison for the admin token. */
export function tokenMatches(given, expected) {
  if (!expected || typeof given !== 'string' || given.length !== expected.length) return false;
  let diff = 0;
  for (let i = 0; i < given.length; i++) diff |= given.charCodeAt(i) ^ expected.charCodeAt(i);
  return diff === 0;
}
