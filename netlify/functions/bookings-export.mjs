// GET /api/bookings.csv — every stored enquiry as an Excel-ready CSV.
// Protected by the BOOKINGS_ADMIN_TOKEN environment variable (set it in Netlify:
// Site configuration -> Environment variables). Send it as ?token=... or a Bearer header.
import { getStore } from '@netlify/blobs';
import { toCsv, tokenMatches } from '../lib/bookings.mjs';

export default async (req) => {
  const expected = process.env.BOOKINGS_ADMIN_TOKEN || '';
  if (!expected) return new Response('Export disabled: set BOOKINGS_ADMIN_TOKEN in Netlify first.', { status: 503 });

  const url = new URL(req.url);
  const auth = req.headers.get('authorization') || '';
  const given = url.searchParams.get('token') || (auth.startsWith('Bearer ') ? auth.slice(7) : '');
  if (!tokenMatches(given, expected)) return new Response('Not allowed', { status: 401 });

  const store = getStore('bookings');
  const { blobs } = await store.list();
  const records = (await Promise.all(blobs.map((b) => store.get(b.key, { type: 'json' })))).filter(Boolean);

  const day = new Date().toISOString().slice(0, 10);
  return new Response(toCsv(records), {
    headers: {
      'content-type': 'text/csv; charset=utf-8',
      'content-disposition': `attachment; filename="hrivibe-bookings-${day}.csv"`,
      'cache-control': 'no-store',
      'x-robots-tag': 'noindex',
    },
  });
};

export const config = { path: '/api/bookings.csv' };
