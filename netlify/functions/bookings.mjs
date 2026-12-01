// /api/bookings — the central booking list used by the HRIVIBE Android app.
//   GET    /api/bookings        every record, newest first (JSON)
//   POST   /api/bookings        add a record from a call, WhatsApp, Instagram or email
//   PATCH  /api/bookings/:id    change fields or status
//   DELETE /api/bookings/:id    remove a record
// PATCH and DELETE may also arrive as POST + X-HTTP-Method-Override (Android HttpURLConnection).
// All of them need the BOOKINGS_ADMIN_TOKEN as a Bearer header.
import { getStore } from '@netlify/blobs';
import { validateBooking, applyUpdate, sortNewestFirst, tokenFrom, tokenMatches } from '../lib/bookings.mjs';

const json = (status, data) => new Response(JSON.stringify(data), {
  status,
  headers: { 'content-type': 'application/json', 'cache-control': 'no-store', 'x-robots-tag': 'noindex' },
});

async function readBody(req) {
  if (Number(req.headers.get('content-length') || 0) > 16000) return { error: json(413, { ok: false, error: 'Too large' }) };
  try { return { body: await req.json() }; } catch { return { error: json(400, { ok: false, error: 'Invalid JSON' }) }; }
}

export default async (req, context) => {
  const expected = process.env.BOOKINGS_ADMIN_TOKEN || '';
  if (!expected) return json(503, { ok: false, error: 'Set BOOKINGS_ADMIN_TOKEN in Netlify first' });
  if (!tokenMatches(tokenFrom(req), expected)) return json(401, { ok: false, error: 'Not allowed' });

  const store = getStore({ name: 'bookings', consistency: 'strong' });
  const id = context.params?.id;
  // Android's HttpURLConnection can't send PATCH, so the app sends POST + this header
  const override = (req.headers.get('x-http-method-override') || '').toUpperCase();
  const method = req.method === 'POST' && ['PATCH', 'DELETE'].includes(override) ? override : req.method;

  if (method === 'DELETE' && id) {
    const existing = await store.get(id, { type: 'json' });
    if (!existing) return json(404, { ok: false, error: 'No such booking' });
    await store.delete(id);
    return json(200, { ok: true, deleted: id });
  }

  if (method === 'GET' && !id) {
    const { blobs } = await store.list();
    const records = (await Promise.all(blobs.map((b) => store.get(b.key, { type: 'json' })))).filter(Boolean);
    return json(200, { ok: true, bookings: sortNewestFirst(records) });
  }

  if (method === 'POST' && !id) {
    const { body, error } = await readBody(req);
    if (error) return error;
    const v = validateBooking(body, new Date(), { trusted: true });
    if (!v.ok) return json(v.status, { ok: false, error: v.error });
    // the app retries with the same id, so a repeat POST updates instead of duplicating
    const existing = await store.get(v.record.id, { type: 'json' });
    if (existing) {
      const u = applyUpdate(existing, body);
      if (!u.ok) return json(u.status, { ok: false, error: u.error });
      await store.setJSON(existing.id, u.record);
      return json(200, { ok: true, booking: u.record });
    }
    await store.setJSON(v.record.id, v.record);
    return json(201, { ok: true, booking: v.record });
  }

  if (method === 'PATCH' && id) {
    const existing = await store.get(id, { type: 'json' });
    if (!existing) return json(404, { ok: false, error: 'No such booking' });
    const { body, error } = await readBody(req);
    if (error) return error;
    const u = applyUpdate(existing, body);
    if (!u.ok) return json(u.status, { ok: false, error: u.error });
    await store.setJSON(id, u.record);
    return json(200, { ok: true, booking: u.record });
  }

  return json(405, { ok: false, error: 'Method not allowed' });
};

export const config = { path: ['/api/bookings', '/api/bookings/:id'] };
