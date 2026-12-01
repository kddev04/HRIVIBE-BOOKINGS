// POST /api/booking — store a website enquiry in Netlify Blobs.
// The website still opens WhatsApp for the visitor; this keeps a central record.
import { getStore } from '@netlify/blobs';
import { validateBooking } from '../lib/bookings.mjs';

const json = (status, data) => new Response(JSON.stringify(data), {
  status,
  headers: { 'content-type': 'application/json', 'cache-control': 'no-store' },
});

export default async (req) => {
  if (req.method !== 'POST') return json(405, { ok: false, error: 'Use POST' });
  const len = Number(req.headers.get('content-length') || 0);
  if (len > 8000) return json(413, { ok: false, error: 'Too large' });

  let body;
  try { body = await req.json(); } catch { return json(400, { ok: false, error: 'Invalid JSON' }); }

  const v = validateBooking(body);
  if (!v.ok) return json(v.status, { ok: v.status < 300, error: v.error });

  const store = getStore({ name: 'bookings', consistency: 'strong' });
  await store.setJSON(v.record.id, v.record);
  return json(201, { ok: true, id: v.record.id });
};

export const config = { path: '/api/booking' };
