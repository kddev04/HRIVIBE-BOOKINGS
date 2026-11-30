# HRIVIBE — website & bookings

Frontend for the HRIVIBE website (Hritik Dutta's indie rock band, with producer-guitarist Ashmit Narula), plus — coming next — an automated booking scanner linked to HRIVIBE's WhatsApp and email, feeding a central database / Excel sheet.

## Structure

```
website/            static site, deploy this folder as-is
  index.html        page markup
  style.css         all styles
  script.js         media engine, Three.js hero, artwork ring, booking form
  _headers          Netlify cache + security headers
  assets/
    audio/          15-second clips of each song (strongest section of the official preview)
    img/            logo, 3D letter faces, album covers, posters, favicons
    media/          live take + band promo (540px for phones, 960px for desktop)
```

No build step: plain HTML, CSS and JS. Three.js loads from jsDelivr at runtime.

## Run locally

```
python -m http.server 5173 --directory website
```

Then open http://localhost:5173. Opening `index.html` by double-click works, but browsers block WebGL from reading local files, so the 3D letters fall back to the flat logo.

## Deploy (Netlify)

- **Drag and drop:** drop the `website` folder on the site's Deploys page.
- **From Git:** connect this repo, leave the build command empty, set the publish directory to `website`.

## Editing content

- Songs, releases and artwork: the `TRACKS`, `RELEASES` and `ARTWORK` lists at the top of `website/script.js`.
- Booking number: `PHONE` in `website/script.js` and the `wa.me` / `tel:` links in `website/index.html`.
- Band photos: each band card in `index.html` has a comment showing where an `<img class="card__photo">` goes.

## Booking flow today

The enquiry form builds a WhatsApp message (name, line-up, event type, date, city, details) and opens `wa.me/917887553248`. At the same moment it posts the enquiry to the booking API, which keeps a central record. The WhatsApp hand-off never waits on the API.

## Booking API (Netlify Functions)

Everything runs on the same Netlify site, on the free tier.

| Endpoint | What it does |
|---|---|
| `POST /api/booking` | Validates an enquiry and stores it in Netlify Blobs (store `bookings`). Bots that fill the hidden spam-trap field are ignored. |
| `GET /api/bookings.csv?token=…` | Downloads every enquiry as a CSV that opens directly in Excel, newest first. |

Code: `netlify/functions/` (handlers) and `netlify/lib/bookings.mjs` (validation + CSV, tested with `npm test`).

**One-time setup in Netlify:** Site configuration → Environment variables → add `BOOKINGS_ADMIN_TOKEN` with a long random value. The export stays disabled until it is set. Then open `https://<your-site>/api/bookings.csv?token=<that value>` to download the sheet.

The Android app uses a second, token-protected endpoint:

| Endpoint | What it does |
|---|---|
| `GET /api/bookings` | Every record as JSON, newest first. |
| `POST /api/bookings` | Add a record from a call, WhatsApp, Instagram or email (the app sends its own id, so retries never duplicate). |
| `PATCH /api/bookings/:id` | Change fields or status: `new`, `replied`, `tentative`, `confirmed`, `done`, `declined`. |
| `DELETE /api/bookings/:id` | Remove a record. |

Records also carry `fee`, `received`, `costs` (whole amounts), `currency` (INR, AED, SGD, THB, MYR, USD, EUR, GBP) and `budget`. Only the app, with the token, can set the money fields; the public form cannot. All of them are in the CSV export.

PATCH and DELETE also accept `POST` with `X-HTTP-Method-Override`, because Android's `HttpURLConnection` can't send PATCH.

## HRIVIBE Desk (Android app)

`android/` is the artist's booking app. It follows the whiteboard: **E**mail, **W**hatsApp (groups and DMs), **I**nstagram DMs and **C**alls all feed one central list.

- **Calls:** when a call connects, an HRIVIBE bubble floats over the call screen. Tap it and talk for the length you picked (15, 30, 45 or 60 s). The words appear live, and the date, time, crowd, occasion, genre, venue, duration and line-up fill in as you speak. A "Was that a booking?" prompt also appears after every call. Android gives the microphone to the call itself, so mid-call capture works best on speaker. Right after hanging up, it always works.
- **WhatsApp and Instagram DMs:** a clear booking ask (or a softer one with a date, or from a number not in contacts) gets the details template back through the notification's own reply box, at most once per person every 3 days. A friend's "party tonight?" doesn't. When they answer, empty fields are filled in. A value that disagrees with what's already there (a new date, say) is never applied by itself: the notification offers **Use Sun 20 Dec** instead.
- **WhatsApp groups ("group manager"):** a lead is logged when Hritik is mentioned (by name or @) with a date or booking talk, or when someone clearly asks to book. The app never replies inside a group.
- **Gmail:** booking emails become E leads. Newsletters, OTPs, shop and ticketing mail are skipped, and company senders get "Hi!" rather than "Hi Events!". There's no auto-reply.
- **Website:** form enquiries come in through the central list. The app checks every 30 minutes and notifies Hritik.
- **Hritik decides:** every lead (WhatsApp, Instagram, groups, Gmail, website) arrives as one notification with the details the app picked out and three buttons: **Confirm <date> · Edit · Decline**. After Confirm or Decline, the next notification offers **Tell them** (sends the confirm or decline message into their chat, or opens WhatsApp, a Gmail draft or Instagram with it typed in) and **Undo**.
- **No wrong dates:** Confirm only appears when the chat names one clear date that is ahead and free. If they give two dates ("19th or 20th Dec"), a weekday that doesn't match ("Saturday 20 Dec", which is a Sunday), or a date that has passed, the notification says so and offers only Edit and Decline. Counts and amounts ("2-3 hours", "50-60 people", "3/4 piece", "1-2 lakh", "7-11pm") are never read as dates. Before confirming, the app checks the date again and refuses to double-book.
- **Money (funds manager):** every booking has a Money card: agreed fee, received so far (+ Payment, Paid in full), costs (band, travel, sound), currency, and the budget they mentioned (picked from chats and calls, e.g. "budget 80k" → ₹80,000). The morning after a gig: "How did it go?" with Mark played and Paid in full. The **Money** tab shows this month's booked / received / costs / what you keep, everything still owed (played and unpaid in red), rupees booked per month, the enquiry-to-gig funnel, and which of E, W, I, C brings the most work. Only confirmed and played gigs count; other currencies are totalled separately, never converted.
- **Test leads:** the Setup test buttons create leads marked (test). They never sync, never count in Money, and Remove test leads clears them and their notifications.
- **Guide:** Today → How the app works explains all of this inside the app.
- **Calendar:** month grid marked like the board: ○ enquiry, △ date on hold, ✸ confirmed, with E / W / I / C letters under each date.
- **Reminders:** the day before a gig, three hours before it, and a follow-up 24 h after an enquiry that hasn't moved.
- **Sync:** Setup → Central bookings list → site address + the `BOOKINGS_ADMIN_TOKEN` value.

Build: open `android/` in Android Studio, or run `gradlew assembleRelease` (JDK 17+). Tests (26: dates, money, budgets, replies): `gradlew testDebugUnitTest`. The release APK is signed with the local debug key so it can be sideloaded. On Android 13+, a sideloaded app needs **App info → ⋮ → Allow restricted settings** before notification access can be switched on.

## Roadmap

- Email: a scheduled Netlify Function that reads the booking inbox into the same store (the phone already logs Gmail notifications).
- Optional: mirror the store into a Google Sheet for live editing.
