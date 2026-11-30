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

The enquiry form builds a WhatsApp message (name, line-up, event type, date, city, details) and opens `wa.me/917887553248`. Nothing is stored server-side yet — that is what the booking scanner will add.

## Roadmap

- Booking scanner API: read enquiries arriving on WhatsApp and email, parse them, and write them to a central DB / Excel sheet.
- Hook the website form into that API as well as WhatsApp.
