import { test } from 'node:test';
import assert from 'node:assert/strict';
import { validateBooking, toCsv, tokenMatches, CSV_COLUMNS } from './bookings.mjs';

const now = new Date('2026-12-01T10:00:00Z');

test('accepts a normal enquiry and builds a record', () => {
  const v = validateBooking({ name: '  Test  Venue ', lineup: 'Three-piece', type: 'Wedding / sangeet', date: '2026-12-24', city: 'Pune', msg: '90 min\nset' }, now);
  assert.equal(v.ok, true);
  assert.equal(v.record.name, 'Test Venue');
  assert.equal(v.record.msg, '90 min set');
  assert.equal(v.record.lineup, 'Three-piece');
  assert.equal(v.record.status, 'new');
  assert.equal(v.record.receivedAt, '2026-12-01T10:00:00.000Z');
  assert.match(v.record.id, /^20261201100000-[a-z0-9]{1,6}$/);
});

test('requires a name', () => {
  const v = validateBooking({ name: '   ' }, now);
  assert.deepEqual([v.ok, v.status], [false, 400]);
});

test('rejects a malformed date', () => {
  const v = validateBooking({ name: 'A', date: '24/12/2026' }, now);
  assert.deepEqual([v.ok, v.status], [false, 400]);
});

test('silently ignores bots that fill the honeypot', () => {
  const v = validateBooking({ name: 'Bot', website: 'http://spam' }, now);
  assert.deepEqual([v.ok, v.status], [false, 202]);
});

test('drops unknown line-ups and caps long fields', () => {
  const v = validateBooking({ name: 'x'.repeat(500), lineup: 'Orchestra' }, now);
  assert.equal(v.record.lineup, '');
  assert.equal(v.record.name.length, 80);
});

test('CSV: header, newest first, quoting, formula guard, BOM', () => {
  const csv = toCsv([
    { id: 'a', receivedAt: '2026-01-01T00:00:00Z', name: 'Old' },
    { id: 'b', receivedAt: '2026-02-01T00:00:00Z', name: '=HYPERLINK("x")', msg: 'He said "hi", ok' },
  ]);
  assert.ok(csv.startsWith('﻿' + CSV_COLUMNS.join(',')));
  const lines = csv.trim().split('\r\n');
  assert.equal(lines.length, 3);
  assert.ok(lines[1].startsWith('b,'), 'newest first');
  assert.ok(lines[1].includes(`"'=HYPERLINK(""x"")"`), 'formula neutralised and quoted');
  assert.ok(lines[1].includes('"He said ""hi"", ok"'));
});

test('admin token comparison', () => {
  assert.equal(tokenMatches('secret-1', 'secret-1'), true);
  assert.equal(tokenMatches('secret-2', 'secret-1'), false);
  assert.equal(tokenMatches('', ''), false);
  assert.equal(tokenMatches(undefined, 'x'), false);
});

import { applyUpdate, normaliseLineup } from './bookings.mjs';

test('public form cannot pick its source, status or notes', () => {
  const v = validateBooking({ name: 'A', source: 'call', status: 'confirmed', notes: 'x', id: 'myown-id-123' }, now);
  assert.deepEqual([v.record.source, v.record.status, v.record.notes], ['website', 'new', '']);
  assert.notEqual(v.record.id, 'myown-id-123');
});

test('the app (trusted) can log a call with its own id and the template fields', () => {
  const v = validateBooking({
    id: 'app-1a2b3c', name: 'Riya', source: 'call', status: 'tentative', date: '2026-12-11', time: '19:30',
    attendees: '150', type: 'Wedding / sangeet', genre: 'Bollywood rock', venue: 'Lawns, Baner', duration: '2 hours', lineup: '3 piece',
  }, now, { trusted: true });
  assert.equal(v.ok, true);
  assert.deepEqual([v.record.id, v.record.source, v.record.status, v.record.lineup], ['app-1a2b3c', 'call', 'tentative', 'Three-piece']);
  assert.equal(v.record.venue, 'Lawns, Baner');
});

test('rejects a malformed time', () => {
  const v = validateBooking({ name: 'A', time: '7pm' }, now, { trusted: true });
  assert.deepEqual([v.ok, v.status], [false, 400]);
});

test('line-up wording from the reply template maps onto the four line-ups', () => {
  assert.equal(normaliseLineup('solo performance'), 'Solo (1 piece, acoustic)');
  assert.equal(normaliseLineup('2 piece band'), 'Duo (2 piece)');
  assert.equal(normaliseLineup('3 piece band'), 'Three-piece');
  assert.equal(normaliseLineup('4 piece band'), 'Full band');
  assert.equal(normaliseLineup('orchestra'), '');
});

test('updates change status and fields, and keep the rest', () => {
  const base = validateBooking({ name: 'Riya', city: 'Pune' }, now).record;
  const u = applyUpdate(base, { status: 'confirmed', date: '2026-12-31' }, new Date('2026-12-02T00:00:00Z'));
  assert.equal(u.ok, true);
  assert.deepEqual([u.record.status, u.record.date, u.record.city, u.record.id], ['confirmed', '2026-12-31', 'Pune', base.id]);
  assert.equal(u.record.updatedAt, '2026-12-02T00:00:00.000Z');
  assert.equal(applyUpdate(base, { status: 'maybe' }).ok, false);
  assert.equal(applyUpdate(base, { name: '' }).ok, false);
});

import { cleanAmount } from './bookings.mjs';

test('money: the app records fee, received and costs; the public form cannot', () => {
  const app = validateBooking({ name: 'Riya', id: 'app-1234567', fee: '45,000', received: '15000', costs: '12000.40', currency: 'inr', budget: '₹40-50k' }, new Date(), { trusted: true });
  assert.equal(app.ok, true);
  assert.equal(app.record.fee, '45000');
  assert.equal(app.record.received, '15000');
  assert.equal(app.record.costs, '12000');
  assert.equal(app.record.currency, 'INR');
  assert.equal(app.record.budget, '₹40-50k');
  const pub = validateBooking({ name: 'Bot', fee: '1', received: '999999', currency: 'USD', budget: '50k' });
  assert.equal(pub.ok, true);
  assert.equal(pub.record.fee, '');
  assert.equal(pub.record.received, '');
  assert.equal(pub.record.currency, '');
  assert.equal(pub.record.budget, '50k');
});

test('money: junk amounts and unknown currencies are dropped, updates keep the rest', () => {
  assert.equal(cleanAmount('45k'), '');
  assert.equal(cleanAmount('-500'), '');
  assert.equal(cleanAmount('1,50,000'), '150000');
  assert.equal(cleanAmount(''), '');
  const base = { id: 'x', name: 'Riya', status: 'confirmed', fee: '45000', received: '', currency: 'INR' };
  const r = applyUpdate(base, { received: '45000', currency: 'XYZ' });
  assert.equal(r.record.fee, '45000');
  assert.equal(r.record.received, '45000');
  assert.equal(r.record.currency, '');
});

test('CSV has the money columns', () => {
  for (const c of ['fee', 'received', 'costs', 'currency', 'budget']) assert.ok(CSV_COLUMNS.includes(c));
});
