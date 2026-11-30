/* =========================================================
   HRIVIBE — site script
   - music: 15-second cuts of the most-played songs, platform links
   - live video (plays only when the visitor presses play)
   - one media engine + Web Audio analyser feeding the visuals
   - Three.js scene: halftone video field + 3D stamp letters
   - 3D artwork ring, lightbox, WhatsApp booking form
   ========================================================= */
(() => {
  'use strict';
  window.HRIVIBE_OK = true;

  /* ---------- helpers ---------- */
  const doc = document;
  const root = doc.documentElement;
  const $ = (s, c = doc) => c.querySelector(s);
  const $$ = (s, c = doc) => Array.from(c.querySelectorAll(s));
  const clamp = (v, a, b) => Math.min(b, Math.max(a, v));
  const lerp = (a, b, t) => a + (b - a) * t;
  const mq = (q) => window.matchMedia(q);
  const safe = (name, fn) => { try { fn(); } catch (e) { console.warn('[hrivibe] ' + name + ' failed', e); } };
  const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

  const reduceMotion = mq('(prefers-reduced-motion: reduce)').matches;
  const finePointer = mq('(pointer: fine)').matches;
  const isFile = location.protocol === 'file:';
  const isMobile = !finePointer || Math.min(screen.width, screen.height) < 700;

  /* =========================================================
     CONTENT — add new songs, releases and artwork here
     ========================================================= */
  const PHONE = '917887553248';

  // Ordered by Spotify "Popular" (most played first). Each clip is the strongest 15 s
  // of the official preview, stored in assets/audio/<id>.m4a.
  const TRACKS = [
    { id: 'raatein-halaatein', title: 'Raatein Halaatein', release: 'Single · 2025', cover: 'raatein-halaatein', len: '5:08',
      spotify: 'https://open.spotify.com/track/3yPIu4QjszJgqcevTPHKZG', apple: 'https://music.apple.com/in/album/raatein-haalatein/1825389922?i=1825389926' },
    { id: 'bichhde-hue-aashiq', title: 'Bichhde Hue Aashiq', release: 'Single · 2024', cover: 'bichhde-hue-aashiq', len: '4:10',
      spotify: 'https://open.spotify.com/track/4BoCMa6cQYqYrgIrMG9F71', apple: 'https://music.apple.com/in/album/bichhde-hue-aashiq/1762129932?i=1762129933' },
    { id: 'raat-humaari', title: 'Raat Humaari', release: 'Single · 2024', cover: 'raat-humaari', len: '4:13',
      spotify: 'https://open.spotify.com/track/1YDUB0aSVMgVJ2A7xib6ti', apple: 'https://music.apple.com/in/album/raat-humaari/1731752024?i=1731752025' },
    { id: 'surmai', title: 'Surmai', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '5:08',
      spotify: 'https://open.spotify.com/track/0aS7vdtDR7dBARVwiOoPKr', apple: 'https://music.apple.com/in/album/surmai/1734667546?i=1734667971' },
    { id: 'stay', title: 'Stay', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '4:05',
      spotify: 'https://open.spotify.com/track/0LWOBkBq0Zh81pcsT8v0dt', apple: 'https://music.apple.com/in/album/stay/1734667546?i=1734667967' },
    { id: 'hua-hai-kya', title: 'Hua Hai Kya?', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '3:40',
      spotify: 'https://open.spotify.com/track/4zwt2YdfhHuMHys4p1uHX1', apple: 'https://music.apple.com/in/album/hua-hai-kya/1734667546?i=1734667975' },
    { id: 'sarfira-musafir', title: 'Sarfira Musafir', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '4:32',
      spotify: 'https://open.spotify.com/track/41Yeqd7DNYrYasGmZl6jC8', apple: 'https://music.apple.com/in/album/sarfira-musafir/1734667546?i=1734667968' },
    { id: 'spaceman', title: 'SPACEMAN', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '4:08',
      spotify: 'https://open.spotify.com/track/5QP5bh8E3t0jcFqtabuP8M', apple: 'https://music.apple.com/in/album/spaceman/1734667546?i=1734667969' },
    { id: 'waves', title: 'Waves', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '4:00',
      spotify: 'https://open.spotify.com/track/3tLZbV8CmrxKoHdRk8PYnu', apple: 'https://music.apple.com/in/album/waves/1734667546?i=1734667974' },
    { id: 'andhere', title: 'Andhere', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '4:08',
      spotify: 'https://open.spotify.com/track/0J1YXXzKz1xeJGcBsPpAKM', apple: 'https://music.apple.com/in/album/andhere/1734667546?i=1734667970' },
    { id: 'yeh-gaana', title: 'Yeh Gaana (feat. Prachi Gole)', release: 'Hrivibe · 2023', cover: 'hrivibe', len: '3:23', unranked: true,
      spotify: 'https://open.spotify.com/track/4e6M5zeTYotyxmRVw3WRg2', apple: 'https://music.apple.com/in/album/yeh-gaana-feat-prachi-gole/1734667546?i=1734667972' },
  ];
  const TRACK = Object.fromEntries(TRACKS.map((t) => [t.id, t]));

  const RELEASES = [
    { title: 'Raatein Halaatein', kind: 'Single · 2025', cover: 'raatein-halaatein', lead: 'raatein-halaatein',
      spotify: 'https://open.spotify.com/album/6tT8Ycqttmv4FKDkPfgGnz', apple: 'https://music.apple.com/in/album/raatein-haalatein/1825389922' },
    { title: 'Bichhde Hue Aashiq', kind: 'Single · 2024', cover: 'bichhde-hue-aashiq', lead: 'bichhde-hue-aashiq',
      spotify: 'https://open.spotify.com/album/3B8Re26jvBtGEIjsF3DhgY', apple: 'https://music.apple.com/in/album/bichhde-hue-aashiq/1762129932' },
    { title: 'Raat Humaari', kind: 'Single · 2024', cover: 'raat-humaari', lead: 'raat-humaari',
      spotify: 'https://open.spotify.com/album/0Kk8hri3A1C5S9fgGyisM7', apple: 'https://music.apple.com/in/album/raat-humaari/1731752024' },
    { title: 'Hrivibe', kind: 'Album · 2023 · 8 songs', cover: 'hrivibe', lead: 'surmai',
      spotify: 'https://open.spotify.com/album/2ppytgNBomgJJCl6PzdZWj', apple: 'https://music.apple.com/in/album/hrivibe/1734667546',
      tracks: ['stay', 'sarfira-musafir', 'spaceman', 'andhere', 'surmai', 'yeh-gaana', 'waves', 'hua-hai-kya'] },
  ];

  const ARTWORK = [
    { src: 'assets/img/poster-zillat.jpg', title: 'HRIVIBE presents ZILLAT', text: 'Wednesday Night Live · 04.11 · 9PM+', pos: '50% 30%' },
    { src: 'assets/img/covers/raatein-halaatein.jpg', title: 'Raatein Halaatein', text: 'Single cover · 2025', pos: '50% 50%' },
    { src: 'assets/img/poster-swig-petercat.jpg', title: 'Tribute to Peter Cat Recording Co.', text: 'Wednesday Night Live · SWIG, S.B. Road · 10.06 · 9PM+', pos: '50% 30%' },
    { src: 'assets/img/jam-shaam-tanha.jpg', title: 'Shaam Tanha (jam)', text: 'POV: we rediscover early 2000s Indian rock for you', pos: '45% 50%' },
    { src: 'assets/img/covers/hrivibe.jpg', title: 'Hrivibe', text: 'Album cover · 2023', pos: '50% 50%' },
    { src: 'assets/img/poster-bardello.jpg', title: 'Bardello · Live Music Night', text: 'feat. Hritik / HRIVIBE · every Wednesday, Pune', pos: '50% 22%' },
    { src: 'assets/img/covers/bichhde-hue-aashiq.jpg', title: 'Bichhde Hue Aashiq', text: 'Single cover · 2024', pos: '50% 50%' },
    { src: 'assets/img/jam-studio.jpg', title: 'Studio session', text: 'Full band in the room', pos: '62% 50%' },
    { src: 'assets/img/stamp-original.jpg', title: 'The stamp', text: 'The original HRIVIBE mark: black ink on bone paper', pos: '50% 50%' },
  ];

  const coverSrc = (c) => 'assets/img/covers/' + c + '.jpg';

  /* ---------- shared state ---------- */
  const state = {
    scrollY: window.scrollY,
    lastScrollY: window.scrollY,
    scrollVel: 0,
    vw: window.innerWidth,
    vh: window.innerHeight,
    mouse: { x: 0, y: 0, sx: 0, sy: 0, u: 0.5, v: 0.5, su: 0.5, sv: 0.5 },
  };
  const tickers = [];
  const onTick = (fn) => tickers.push(fn);

  /* =========================================================
     MEDIA ENGINE: snippets + live video, one at a time
     ========================================================= */
  const video = $('#liveVideo');
  const player = $('#player');
  const snd = new Audio();
  snd.preload = 'none';

  const audio = {
    ctx: null, analyser: null, data: null, sources: new Map(),
    level: 0,
    bands: new Float32Array(7), bandMax: new Float32Array(7).fill(0.25),
    spectrum: new Float32Array(48), specMax: 0.3,
  };

  // Route an element through the analyser. Called only from a click, so the context may start.
  function connect(el) {
    if (isFile) return; // file:// media counts as cross-origin: an analyser would output silence
    const AC = window.AudioContext || window.webkitAudioContext;
    if (!AC) return;
    try {
      if (!audio.ctx) {
        audio.ctx = new AC();
        audio.analyser = audio.ctx.createAnalyser();
        audio.analyser.fftSize = 512;
        audio.analyser.smoothingTimeConstant = 0.72;
        audio.analyser.connect(audio.ctx.destination);
        audio.data = new Uint8Array(audio.analyser.frequencyBinCount);
      }
      if (!audio.sources.has(el)) {
        const src = audio.ctx.createMediaElementSource(el);
        src.connect(audio.analyser);
        audio.sources.set(el, src);
      }
      if (audio.ctx.state === 'suspended') audio.ctx.resume().catch(() => {});
    } catch (e) {
      console.warn('[hrivibe] audio analyser unavailable', e);
    }
  }

  /* ---------- booking promo: muted ambient loop, sound only on request ---------- */
  const promo = { el: $('#promoVideo'), box: $('#promo'), btn: $('#promoSound'), loaded: false, visible: false };
  function mutePromo() {
    if (!promo.el || promo.el.muted) return;
    promo.el.muted = true;
    promo.box.classList.remove('is-sound');
    promo.btn.setAttribute('aria-pressed', 'false');
    $('span', promo.btn).textContent = 'Watch with sound';
    if (!promo.visible) promo.el.pause();
  }

  /* ---------- billboard: the promo loops muted at the top, sound on request ---------- */
  const bb = { el: $('#bbVideo'), box: $('#top'), mute: $('#bbMute'), visible: true };
  function setBBSound(on) {
    if (!bb.el) return;
    bb.el.muted = !on;
    bb.box.classList.toggle('is-sound', on);
    bb.mute.setAttribute('aria-pressed', String(on));
    bb.mute.setAttribute('aria-label', on ? 'Mute promo' : 'Unmute promo');
  }
  function muteBB() { if (bb.el && !bb.el.muted) setBBSound(false); }

  /* ---------- live sets: one gig clip at a time ---------- */
  const sets = { cur: null };
  function pauseSets() { if (sets.cur && !sets.cur.paused) sets.cur.pause(); }

  const media = { el: null, trackId: null };
  const np = {
    box: $('#np'), cover: $('#npCover'), title: $('#npTitle'), sub: $('#npSub'),
    bar: $('#npBar'), full: $('#npFull'), stop: $('#npStop'), hideT: 0,
  };

  function npShow({ cover, title, sub, href, label, external }) {
    clearTimeout(np.hideT);
    np.cover.src = cover;
    np.title.textContent = title;
    np.sub.textContent = sub;
    np.full.hidden = !href;
    if (href) {
      np.full.href = href;
      np.full.textContent = label;
      if (external) { np.full.target = '_blank'; np.full.rel = 'noopener'; } else { np.full.removeAttribute('target'); np.full.removeAttribute('rel'); }
    }
    np.bar.style.width = '0%';
    np.box.hidden = false;
  }
  function npHide(delay) {
    clearTimeout(np.hideT);
    np.hideT = setTimeout(() => { np.box.hidden = true; }, delay || 0);
  }

  function markTrack(id, cls, on) {
    if (!id) return;
    $$('[data-track="' + id + '"]').forEach((el) => el.classList.toggle(cls, on));
    $$('[data-play="' + id + '"]').forEach((b) => {
      b.classList.toggle(cls, on);
      if (cls === 'is-playing') b.setAttribute('aria-pressed', String(on));
    });
  }

  // pause the embedded YouTube video (if loaded) so two things never play at once
  function pauseMV() {
    const f = $('#mvFrame iframe');
    if (f && f.contentWindow) f.contentWindow.postMessage(JSON.stringify({ event: 'command', func: 'pauseVideo', args: [] }), '*');
  }

  function resetProgress(id) {
    if (id) $$('[data-track="' + id + '"]').forEach((el) => el.style.setProperty('--p', '0'));
  }

  function stopSnippet() {
    if (!snd.paused) snd.pause();
    markTrack(media.trackId, 'is-playing', false);
    resetProgress(media.trackId);
    if (media.el === snd) media.el = null;
  }

  function playTrack(id) {
    const t = TRACK[id];
    if (!t) return;
    // same track tapped again: stop it
    if (media.trackId === id && media.el === snd && !snd.paused) {
      stopSnippet();
      npHide(0);
      return;
    }
    if (!video.paused) video.pause();
    stopSnippet();
    pauseMV();
    mutePromo();
    muteBB();
    pauseSets();
    $$('.is-done').forEach((el) => el.classList.remove('is-done'));
    media.trackId = id;
    media.el = snd;
    snd.src = 'assets/audio/' + id + '.m4a';
    connect(snd);
    try { snd.currentTime = 0; } catch (e) { /* not loaded yet */ }
    const p = snd.play();
    if (p && p.catch) {
      p.catch(() => {
        markTrack(id, 'is-playing', false);
        npShow({ cover: coverSrc(t.cover), title: t.title, sub: 'Could not play here. Hear it on Spotify', href: t.spotify, label: 'Spotify ↗', external: true });
      });
    }
    markTrack(id, 'is-playing', true);
    npShow({ cover: coverSrc(t.cover), title: t.title, sub: '15-second cut · ' + t.release, href: t.spotify, label: 'Full song ↗', external: true });
  }

  snd.addEventListener('ended', () => {
    const id = media.trackId;
    const t = TRACK[id];
    markTrack(id, 'is-playing', false);
    markTrack(id, 'is-done', true);
    resetProgress(id);
    media.el = null;
    if (t) {
      np.title.textContent = 'Liked ' + t.title + '?';
      np.sub.textContent = 'Full song on Spotify, or book them to hear it live';
      np.bar.style.width = '100%';
      npHide(9000);
    }
  });

  doc.addEventListener('click', (e) => {
    const b = e.target.closest('[data-play]');
    if (!b) return;
    e.preventDefault();
    playTrack(b.getAttribute('data-play'));
  });

  np.stop.addEventListener('click', () => {
    if (media.el === video) video.pause();
    stopSnippet();
    npHide(0);
  });

  // progress for snippet UI
  onTick(() => {
    if (media.el !== snd || snd.paused) return;
    const d = snd.duration && isFinite(snd.duration) ? snd.duration : 15;
    const p = clamp(snd.currentTime / d, 0, 1);
    $$('[data-track="' + media.trackId + '"]').forEach((el) => el.style.setProperty('--p', p.toFixed(4)));
    np.bar.style.width = (p * 100).toFixed(1) + '%';
  });

  /* ---------- live video: plays only when the visitor presses play ---------- */
  const playBtn = $('#playBtn');
  const muteBtn = $('#muteBtn');
  const seek = $('#seek');
  const timeEl = $('#time');
  const fmt = (s) => (isFinite(s) ? Math.floor(s / 60) + ':' + String(Math.floor(s % 60)).padStart(2, '0') : '0:00');

  function syncPlayer() {
    const playing = !video.paused;
    player.classList.toggle('is-playing', playing);
    player.classList.toggle('is-muted', video.muted);
    playBtn.setAttribute('aria-label', playing ? 'Pause' : 'Play');
    muteBtn.setAttribute('aria-label', video.muted ? 'Unmute' : 'Mute');
  }

  function playVideo() {
    stopSnippet();
    pauseMV();
    mutePromo();
    muteBB();
    pauseSets();
    media.el = video;
    video.muted = false;
    connect(video);
    const p = video.play();
    if (p && p.catch) p.catch(() => { video.muted = true; video.play().catch(() => {}); });
    npShow({ cover: 'assets/media/hrivibe-live-poster.jpg', title: 'Live take', sub: 'Hritik / HRIVIBE · acoustic', href: '#book', label: 'Book ↓', external: false });
  }

  safe('player', () => {
    ['play', 'pause', 'volumechange', 'ended'].forEach((ev) => video.addEventListener(ev, syncPlayer));
    video.addEventListener('pause', () => { if (media.el === video) npHide(0); });
    $('#bigPlay').addEventListener('click', playVideo);
    video.addEventListener('click', () => { if (!video.paused) video.pause(); });
    playBtn.addEventListener('click', () => { if (video.paused) playVideo(); else video.pause(); });
    muteBtn.addEventListener('click', () => {
      video.muted = !video.muted;
      if (!video.muted) connect(video);
    });
    const updateSeek = () => {
      const d = video.duration || 0;
      const p = d ? video.currentTime / d : 0;
      if (!seek.matches(':active')) seek.value = String(Math.round(p * 1000));
      seek.style.setProperty('--p', (p * 100).toFixed(2) + '%');
      timeEl.textContent = fmt(video.currentTime);
      if (media.el === video) np.bar.style.width = (p * 100).toFixed(1) + '%';
    };
    video.addEventListener('timeupdate', updateSeek);
    video.addEventListener('loadedmetadata', updateSeek);
    seek.addEventListener('input', () => {
      const d = video.duration || 0;
      if (d) video.currentTime = (Number(seek.value) / 1000) * d;
      seek.style.setProperty('--p', (Number(seek.value) / 10).toFixed(2) + '%');
    });
    syncPlayer();
  });

  /* ---------- music video: load YouTube only when asked ---------- */
  safe('mv', () => {
    const btn = $('#mvPlay');
    btn.addEventListener('click', () => {
      if (!video.paused) video.pause();
      stopSnippet();
      mutePromo();
      muteBB();
      pauseSets();
      npHide(0);
      const f = doc.createElement('iframe');
      f.src = 'https://www.youtube-nocookie.com/embed/xUbjenoV8HQ?autoplay=1&rel=0&playsinline=1&enablejsapi=1';
      f.title = 'Raatein Halaatein (Official Music Video)';
      f.allow = 'autoplay; encrypted-media; picture-in-picture; fullscreen';
      f.allowFullscreen = true;
      f.referrerPolicy = 'strict-origin-when-cross-origin';
      $('#mvFrame').replaceChildren(f);
    });
  });

  safe('promo', () => {
    const v = promo.el;
    if (!v) return;
    v.muted = true;
    v.setAttribute('muted', '');
    const conn = navigator.connection || {};
    const small = window.innerWidth <= 760 || conn.saveData || /(^|-)2g$/.test(conn.effectiveType || '');
    const load = () => {
      if (promo.loaded) return;
      promo.loaded = true;
      v.src = v.getAttribute(small ? 'data-src-small' : 'data-src-large');
      v.load();
    };
    const tryPlay = () => { const p = v.play(); if (p && p.catch) p.catch(() => {}); };

    if ('IntersectionObserver' in window) {
      // start fetching a little before the section arrives, never on first paint
      new IntersectionObserver((es) => { if (es[0].isIntersecting) load(); }, { rootMargin: '600px 0px' }).observe(promo.box);
      new IntersectionObserver((es) => {
        promo.visible = es[0].isIntersecting;
        if (promo.visible && !reduceMotion) { load(); tryPlay(); }
        else if (!promo.visible && v.muted) v.pause();
      }, { threshold: 0.15 }).observe(promo.box);
    } else { load(); }

    promo.btn.addEventListener('click', () => {
      if (v.muted) {
        if (!video.paused) video.pause();
        stopSnippet();
        pauseMV();
        muteBB();
        pauseSets();
        npHide(0);
        load();
        v.muted = false;
        try { v.currentTime = 0; } catch (e) { /* not ready */ }
        tryPlay();
        promo.box.classList.add('is-sound');
        promo.btn.setAttribute('aria-pressed', 'true');
        $('span', promo.btn).textContent = 'Mute promo';
      } else {
        mutePromo();
      }
    });
  });

  /* ---------- audio analysis every frame -> 7 bands (one per letter) + 48 bars ---------- */
  const bandTarget = new Float32Array(7);
  const specTarget = new Float32Array(48);
  onTick((t) => {
    const el = media.el;
    const playing = !!el && !el.paused && !el.ended && el.readyState > 2;
    const live = playing && !el.muted && audio.sources.has(el) && audio.ctx && audio.ctx.state === 'running';

    if (live) {
      const d = audio.data;
      audio.analyser.getByteFrequencyData(d);
      for (let b = 0; b < 7; b++) {
        const lo = Math.floor(Math.pow(200, b / 7));
        const hi = Math.max(lo + 1, Math.floor(Math.pow(200, (b + 1) / 7)));
        let s = 0;
        for (let i = lo; i < hi; i++) s += d[i];
        const v = s / (hi - lo) / 255;
        audio.bandMax[b] = Math.max(audio.bandMax[b] * 0.996, v, 0.12);
        bandTarget[b] = Math.pow(clamp(v / audio.bandMax[b], 0, 1), 2.2);
      }
      let gmax = 0;
      for (let k = 0; k < 48; k++) {
        const lo = Math.floor(2 * Math.pow(110, k / 48));
        const hi = Math.max(lo + 1, Math.floor(2 * Math.pow(110, (k + 1) / 48)));
        let s = 0;
        for (let i = lo; i < hi; i++) s += d[i];
        const v = s / (hi - lo) / 255;
        specTarget[k] = v;
        if (v > gmax) gmax = v;
      }
      audio.specMax = Math.max(audio.specMax * 0.997, gmax, 0.2);
      for (let k = 0; k < 48; k++) specTarget[k] = clamp(specTarget[k] / audio.specMax, 0, 1);
    } else if (playing) {
      // no analyser available: a believable synthetic groove so visuals still breathe
      const beat = Math.pow(Math.max(0, Math.sin(t * Math.PI * 2 * 1.25)), 10);
      for (let b = 0; b < 7; b++) {
        bandTarget[b] = clamp(0.18 + 0.22 * Math.sin(t * (1.7 + b * 0.53) + b * 1.9) * Math.sin(t * 0.9 + b) + beat * (b < 2 ? 0.7 : 0.25), 0, 1);
      }
      for (let k = 0; k < 48; k++) {
        specTarget[k] = clamp((0.32 + 0.3 * Math.sin(t * 3.1 + k * 0.41) * Math.sin(t * 1.3 + k * 0.13) + beat * 0.5) * (1 - k / 64), 0, 1);
      }
    } else {
      bandTarget.fill(0);
      for (let k = 0; k < 48; k++) specTarget[k] = 0.04;
    }

    let lvl = 0;
    for (let b = 0; b < 7; b++) {
      const cur = audio.bands[b];
      const tg = bandTarget[b];
      audio.bands[b] = tg > cur ? lerp(cur, tg, 0.55) : lerp(cur, tg, 0.1);
      lvl += audio.bands[b];
    }
    audio.level = lvl / 7;
    for (let k = 0; k < 48; k++) {
      const cur = audio.spectrum[k];
      audio.spectrum[k] = specTarget[k] > cur ? specTarget[k] : cur * 0.9 + specTarget[k] * 0.1;
    }
  });

  /* visualizer bars in the live section */
  safe('viz', () => {
    const c = $('#viz');
    if (!c) return;
    const ctx = c.getContext('2d');
    let visible = false;
    let w = 0, h = 0;
    new IntersectionObserver((es) => { visible = es[0].isIntersecting; }).observe(c);
    onTick(() => {
      if (!visible || !ctx) return;
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const cw = c.clientWidth, ch = c.clientHeight;
      if (cw !== w || ch !== h) {
        w = cw; h = ch;
        c.width = Math.round(w * dpr);
        c.height = Math.round(h * dpr);
      }
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      ctx.clearRect(0, 0, w, h);
      const n = 48;
      const bw = w / n;
      for (let i = 0; i < n; i++) {
        const v = audio.spectrum[i];
        const bh = Math.max(2, v * (h - 6));
        const x = i * bw + 1;
        ctx.fillStyle = 'rgba(239,231,217,0.88)';
        ctx.fillRect(x, h - bh, Math.max(1, bw - 2), bh);
        ctx.fillStyle = '#f0d24a';
        ctx.fillRect(x, h - bh - 4, Math.max(1, bw - 2), 2);
      }
    });
  });

  /* =========================================================
     MUSIC: ranked list + releases (built from the data above)
     ========================================================= */
  const ringSvg = '<svg class="ring" viewBox="0 0 44 44" aria-hidden="true"><circle class="track" cx="22" cy="22" r="20"/><circle class="prog" cx="22" cy="22" r="20"/></svg>';
  const icons = '<svg class="i-play" viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg><svg class="i-pause" viewBox="0 0 24 24" aria-hidden="true"><path d="M7 5h4v14H7zM13 5h4v14h-4z"/></svg>';

  safe('tracks', () => {
    const list = $('#trackList');
    // #1 is the featured card, so the list starts at #2
    list.innerHTML = TRACKS.filter((t, i) => i > 0 && !t.unranked).map((t) => {
      const n = String(TRACKS.indexOf(t) + 1).padStart(2, '0');
      return '<li class="trk" data-track="' + t.id + '">' +
        '<span class="trk__n">' + n + '</span>' +
        '<img class="trk__cover" src="' + coverSrc(t.cover) + '" alt="" width="48" height="48" loading="lazy">' +
        '<div class="trk__info"><p class="trk__title">' + esc(t.title) + '</p><p class="trk__meta">' + esc(t.release) + ' · ' + t.len + '</p>' +
        '<p class="nudge">Liked it? <a href="' + t.spotify + '" target="_blank" rel="noopener">Full song ↗</a> or <a href="#book">book it live ↓</a></p></div>' +
        '<a class="trk__ext" href="' + t.spotify + '" target="_blank" rel="noopener" aria-label="' + esc(t.title) + ' on Spotify">↗</a>' +
        '<button class="trk__play" type="button" data-play="' + t.id + '" aria-pressed="false" aria-label="Play 15 seconds of ' + esc(t.title) + '">' + ringSvg + icons + '</button>' +
        '</li>';
    }).join('');
  });

  safe('releases', () => {
    $('#sleeves').innerHTML = RELEASES.map((r) => {
      const lead = TRACK[r.lead];
      const tl = r.tracks
        ? '<details><summary>Tracklist</summary><ol>' + r.tracks.map((id) => '<li><a href="' + TRACK[id].spotify + '" target="_blank" rel="noopener">' + esc(TRACK[id].title) + '</a></li>').join('') + '</ol></details>'
        : '';
      return '<li class="sleeve" data-track="' + r.lead + '" data-reveal>' +
        '<button class="sleeve__cover" type="button" data-play="' + r.lead + '" aria-pressed="false" aria-label="Play 15 seconds of ' + esc(lead.title) + ' from ' + esc(r.title) + '">' +
        '<img src="' + coverSrc(r.cover) + '" alt="' + esc(r.title) + ' cover art" width="640" height="640" loading="lazy">' +
        '<span class="sleeve__play" aria-hidden="true">' + icons + '</span></button>' +
        '<h4 class="sleeve__title">' + esc(r.title) + '</h4>' +
        '<p class="sleeve__meta">' + esc(r.kind) + '</p>' +
        '<p class="sleeve__links"><a href="' + r.spotify + '" target="_blank" rel="noopener">Spotify ↗</a><a href="' + r.apple + '" target="_blank" rel="noopener">Apple Music ↗</a></p>' +
        tl + '</li>';
    }).join('');
  });

  safe('crate', () => {
    $('#crate').innerHTML = RELEASES.map((r) => {
      const lead = TRACK[r.lead];
      return '<li data-track="' + r.lead + '"><button type="button" data-play="' + r.lead + '" aria-pressed="false" aria-label="' + esc(r.title) + ', ' + esc(r.kind) + '. Play 15 seconds of ' + esc(lead.title) + '">' +
        '<img src="' + coverSrc(r.cover) + '" alt="" width="320" height="320">' +
        '<span class="crate__play" aria-hidden="true">' + icons + '</span>' +
        '<span class="crate__t">' + esc(r.title) + '</span><span class="crate__y">' + esc(r.kind.split(' · ').slice(0, 2).join(' · ')) + '</span>' +
        '</button></li>';
    }).join('');
  });

  safe('heroLive', () => {
    const hl = $('#heroLive');
    if (!hl) return;
    hl.addEventListener('click', () => {
      playVideo();
      $('#live').scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'center' });
    });
  });

  safe('billboard', () => {
    const v = bb.el;
    if (!v) return;
    v.muted = true;
    v.setAttribute('muted', '');
    const conn = navigator.connection || {};
    const small = window.innerWidth <= 760 || conn.saveData || /(^|-)2g$/.test(conn.effectiveType || '');
    v.src = v.getAttribute(small ? 'data-src-small' : 'data-src-large');
    const tryPlay = () => { const p = v.play(); if (p && p.catch) p.catch(() => {}); };
    tryPlay();
    // loop only while the card is on screen: saves battery and data on phones
    if ('IntersectionObserver' in window) {
      new IntersectionObserver((es) => {
        bb.visible = es[0].isIntersecting;
        if (bb.visible) tryPlay(); else v.pause();
      }, { threshold: 0.2 }).observe($('.bb__card'));
    }
    const startSound = (restart) => {
      if (!video.paused) video.pause();
      stopSnippet();
      pauseMV();
      mutePromo();
      pauseSets();
      npHide(0);
      if (restart) { try { v.currentTime = 0; } catch (e) { /* not ready */ } }
      setBBSound(true);
      tryPlay();
    };
    bb.mute.addEventListener('click', () => { if (v.muted) startSound(false); else setBBSound(false); });
    $('#bbPlay').addEventListener('click', () => startSound(true));
  });

  safe('top10', () => {
    const list = $('#top10');
    list.innerHTML = TRACKS.filter((t) => !t.unranked).slice(0, 10).map((t, i) =>
      '<li data-track="' + t.id + '">' +
      '<button class="t10" type="button" data-play="' + t.id + '" aria-pressed="false" aria-label="Number ' + (i + 1) + ', ' + esc(t.title) + '. Play 15 seconds">' +
      '<span class="t10__n" aria-hidden="true">' + (i + 1) + '</span>' +
      '<span class="t10__c"><img src="' + coverSrc(t.cover) + '" alt="" width="320" height="320" loading="lazy"><span class="t10__p" aria-hidden="true">' + icons + '</span></span>' +
      '</button>' +
      '<span class="t10__meta"><span class="t10__t">' + esc(t.title) + '</span><span class="t10__m">' + esc(t.release) + '</span></span>' +
      '</li>'
    ).join('');
  });

  safe('rowArrows', () => {
    $$('[data-scroll]').forEach((b) => b.addEventListener('click', () => {
      const track = $('#' + b.getAttribute('data-scroll'));
      track.scrollBy({ left: Number(b.getAttribute('data-dir')) * track.clientWidth * 0.8, behavior: reduceMotion ? 'auto' : 'smooth' });
    }));
  });

  safe('watch', () => {
    const go = (sel) => { const el = $(sel); if (el) el.scrollIntoView({ behavior: reduceMotion ? 'auto' : 'smooth', block: 'center' }); };
    $$('[data-watch]').forEach((b) => b.addEventListener('click', () => {
      const w = b.getAttribute('data-watch');
      if (w === 'live') { playVideo(); go('#player'); }
      else if (w === 'mv') { go('#mv'); const mb = $('#mvPlay'); if (mb) mb.click(); }
      else if (w === 'promo') { go('.bb__card'); $('#bbPlay').click(); }
      else if (w === 'art') { go('#artwork'); }
      else if (w === 'sets') { go('#sets'); }
    }));
  });

  safe('sets', () => {
    const SETS = [
      { id: 'o-sanam', lang: 'hi', title: 'O Sanam', sub: 'Bollywood rock' },
      { id: 'agar-tum-saath-ho', lang: 'hi', title: 'Agar Tum Saath Ho', sub: 'Rock version · festival crowd' },
      { id: 'kyu-chalti-hai-pavan', lang: 'hi', title: 'Kyu Chalti Hai Pavan', sub: 'Bollywood rock' },
      { id: 'hotel-california', lang: 'en', title: 'Hotel California', sub: 'Classic rock' },
      { id: 'yellow', lang: 'en', title: 'Yellow', sub: 'Rock' },
      { id: 'summer-of-69', lang: 'en', title: 'Summer of 69', sub: 'Duo set' },
    ];
    const LANG = { hi: 'Hindi', en: 'English' };
    const row = $('#setsRow');
    if (!row) return;
    row.innerHTML = SETS.map((s) =>
      '<li class="set" data-lang="' + s.lang + '">' +
      '<button class="set__btn" type="button" data-set="' + s.id + '" aria-pressed="false" aria-label="Play ' + esc(s.title) + ', ' + LANG[s.lang] + ' set, 20 seconds">' +
      '<video class="set__v" poster="assets/media/samples/' + s.id + '.jpg" preload="none" playsinline></video>' +
      '<span class="set__lang">' + LANG[s.lang] + '</span>' +
      '<span class="set__p" aria-hidden="true">' + icons + '</span>' +
      '<span class="set__bar" aria-hidden="true"></span>' +
      '</button>' +
      '<span class="set__t">' + esc(s.title) + '</span><span class="set__s">' + esc(s.sub) + ' · live</span>' +
      '</li>'
    ).join('');

    const mark = (btn, on) => { btn.classList.toggle('is-playing', on); btn.setAttribute('aria-pressed', String(on)); };
    $$('.set__btn', row).forEach((btn) => {
      const v = $('video', btn);
      v.addEventListener('pause', () => mark(btn, false));
      v.addEventListener('play', () => mark(btn, true));
      v.addEventListener('ended', () => { mark(btn, false); btn.style.setProperty('--p', '0'); });
      v.addEventListener('timeupdate', () => btn.style.setProperty('--p', v.duration ? (v.currentTime / v.duration).toFixed(3) : '0'));
      btn.addEventListener('click', () => {
        if (sets.cur === v && !v.paused) { v.pause(); return; }
        if (!video.paused) video.pause();
        stopSnippet();
        pauseMV();
        mutePromo();
        muteBB();
        pauseSets();
        npHide(0);
        if (!v.src) v.src = 'assets/media/samples/' + btn.getAttribute('data-set') + '.mp4';
        sets.cur = v;
        connect(v);
        const p = v.play();
        if (p && p.catch) p.catch(() => mark(btn, false));
      });
    });

    // keep a clip from playing on after it scrolls away
    if ('IntersectionObserver' in window) {
      new IntersectionObserver((es) => { if (!es[0].isIntersecting) pauseSets(); }, { threshold: 0 }).observe(row);
    }

    const filters = $$('[data-lang]', $('.sets__filter'));
    filters.forEach((b) => b.addEventListener('click', () => {
      const lang = b.getAttribute('data-lang');
      filters.forEach((x) => x.setAttribute('aria-pressed', String(x === b)));
      $$('.set', row).forEach((li) => { li.hidden = lang !== 'all' && li.getAttribute('data-lang') !== lang; });
      if (sets.cur && sets.cur.closest('.set').hidden) pauseSets();
      row.scrollTo({ left: 0 });
    }));
  });

  /* app-bar tabs follow the section in view */
  safe('tabs', () => {
    if (!('IntersectionObserver' in window)) return;
    const tabs = $$('[data-tab]');
    const setTab = (id) => tabs.forEach((t) => t.classList.toggle('is-active', t.getAttribute('data-tab') === id));
    const map = { hero: 'top' };
    const to = new IntersectionObserver((es) => {
      es.forEach((en) => {
        if (!en.isIntersecting) return;
        const id = map[en.target.id] || en.target.id;
        setTab(id);
        const chip = $('.tabs-m [data-tab="' + id + '"]');
        const bar = $('.tabs-m');
        if (chip && bar && getComputedStyle(bar).display !== 'none') bar.scrollTo({ left: chip.offsetLeft - 16, behavior: 'smooth' });
      });
    }, { rootMargin: '-45% 0px -45% 0px' });
    $$('main > section[id]').forEach((sec) => to.observe(sec));
  });

  /* the page light follows the album cover of the section in view */
  safe('mood', () => {
    if (!('IntersectionObserver' in window)) return;
    const mo = new IntersectionObserver((es) => {
      es.forEach((en) => { if (en.isIntersecting) doc.body.setAttribute('data-mood', en.target.getAttribute('data-mood')); });
    }, { rootMargin: '-45% 0px -45% 0px' });
    $$('[data-mood]').forEach((sec) => mo.observe(sec));
  });

  /* =========================================================
     TEXT: split headings + reveals
     ========================================================= */
  safe('split', () => {
    $$('.split').forEach((el) => {
      const text = el.textContent.trim().replace(/\s+/g, ' ');
      el.setAttribute('aria-label', text);
      let i = 0;
      el.innerHTML = text.split(' ').map((w) =>
        '<span class="w" aria-hidden="true">' +
        Array.from(w).map((ch) => '<span class="ch" style="--i:' + (i++) + '">' + esc(ch) + '</span>').join('') +
        '</span>'
      ).join(' ');
    });
  });

  const io = ('IntersectionObserver' in window)
    ? new IntersectionObserver((entries) => {
      entries.forEach((en) => {
        if (en.isIntersecting) {
          en.target.classList.add('in');
          io.unobserve(en.target);
        }
      });
    }, { threshold: 0.12, rootMargin: '0px 0px -6% 0px' })
    : null;

  safe('reveals', () => {
    $$('.card').forEach((c) => c.setAttribute('data-reveal-card', ''));
    const els = $$('main > section [data-reveal], main > section .split, [data-reveal-card]');
    if (!io) { els.forEach((el) => el.classList.add('in')); return; }
    els.forEach((el) => io.observe(el));
  });

  /* =========================================================
     TILT (desktop pointer) / scroll-tilt (touch)
     ========================================================= */
  safe('tilt', () => {
    const els = $$('[data-tilt]');
    if (reduceMotion) return;
    if (finePointer) {
      els.forEach((el) => {
        const max = el.classList.contains('card') ? 8 : 6;
        el.addEventListener('pointermove', (e) => {
          const r = el.getBoundingClientRect();
          const px = (e.clientX - r.left) / r.width;
          const py = (e.clientY - r.top) / r.height;
          el.style.setProperty('--ry', ((px - 0.5) * max * 2).toFixed(2) + 'deg');
          el.style.setProperty('--rx', ((0.5 - py) * max * 2).toFixed(2) + 'deg');
        });
        el.addEventListener('pointerleave', () => {
          el.style.setProperty('--rx', '0deg');
          el.style.setProperty('--ry', '0deg');
        });
      });
    } else {
      onTick(() => {
        const vh = state.vh;
        els.forEach((el) => {
          const r = el.getBoundingClientRect();
          if (r.bottom < 0 || r.top > vh) return;
          const c = (r.top + r.height / 2) / vh - 0.5;
          el.style.setProperty('--rx', (c * -12).toFixed(2) + 'deg');
        });
      });
    }
  });

  /* =========================================================
     NAV
     ========================================================= */
  safe('nav', () => {
    const nav = $('#nav');
    const btn = $('#menuBtn');
    const menu = $('#mobileMenu');
    const setMenu = (open) => {
      btn.setAttribute('aria-expanded', String(open));
      menu.hidden = !open;
      doc.body.classList.toggle('locked', open);
      nav.classList.remove('is-hidden');
    };
    btn.addEventListener('click', () => setMenu(menu.hidden));
    $$('a', menu).forEach((a) => a.addEventListener('click', () => setMenu(false)));
    doc.addEventListener('keydown', (e) => { if (e.key === 'Escape' && !menu.hidden) { setMenu(false); btn.focus(); } });

    let last = window.scrollY;
    const onScroll = () => {
      const y = window.scrollY;
      nav.classList.toggle('is-scrolled', y > 30);
      if (menu.hidden) {
        if (y > state.vh * 0.7 && y > last + 4) nav.classList.add('is-hidden');
        else if (y < last - 4 || y < state.vh * 0.7) nav.classList.remove('is-hidden');
      }
      last = y;
    };
    window.addEventListener('scroll', onScroll, { passive: true });
    onScroll();

    const year = $('#year');
    if (year) year.textContent = String(new Date().getFullYear());
  });

  /* pointer for the 3D scene */
  window.addEventListener('pointermove', (e) => {
    state.mouse.x = (e.clientX / state.vw) * 2 - 1;
    state.mouse.y = (e.clientY / state.vh) * 2 - 1;
    state.mouse.u = e.clientX / state.vw;
    state.mouse.v = 1 - e.clientY / state.vh;
  }, { passive: true });

  /* scroll velocity -> tape skew */
  safe('tapes', () => {
    const tapes = $$('.tape');
    onTick(() => {
      const y = window.scrollY;
      const v = y - state.lastScrollY;
      state.lastScrollY = y;
      state.scrollY = y;
      state.scrollVel = lerp(state.scrollVel, v, 0.12);
      if (reduceMotion) return;
      const sk = clamp(state.scrollVel * 0.35, -10, 10).toFixed(2) + 'deg';
      tapes.forEach((t) => t.style.setProperty('--skew', sk));
    });
  });

  /* =========================================================
     ARTWORK RING + LIGHTBOX
     ========================================================= */
  const lightbox = { open: () => {} };

  safe('ring', () => {
    const ring = $('#ring');
    const stage = $('#ringStage');
    const caption = $('#ringCaption');
    const N = ARTWORK.length;
    const step = 360 / N;
    let rot = 0, target = 0, vel = 0;
    let dragging = false, lastX = 0, moved = 0;
    let radius = 0, inView = false, lastInteract = 0, lastAuto = 0, active = -1;

    ARTWORK.forEach((a, i) => {
      const fig = doc.createElement('figure');
      fig.className = 'ring-item';
      fig.innerHTML =
        '<button type="button" aria-label="Open artwork: ' + esc(a.title) + '">' +
        '<img src="' + esc(a.src) + '" alt="' + esc(a.title) + '" loading="lazy" draggable="false" style="object-position:' + esc(a.pos || '50% 50%') + '">' +
        '</button><figcaption>' + esc(a.title) + '</figcaption>';
      fig.querySelector('button').addEventListener('click', () => {
        if (moved > 6) return;
        if (i === active) lightbox.open(i);
        else goTo(i);
      });
      ring.appendChild(fig);
    });
    const items = $$('.ring-item', ring);

    function measure() {
      const w = parseFloat(getComputedStyle(stage).getPropertyValue('--item-w')) || 300;
      radius = Math.round((w / 2) / Math.tan(Math.PI / N) + w * 0.2);
      items.forEach((it, i) => { it.style.transform = 'rotateY(' + (i * step) + 'deg) translateZ(' + radius + 'px)'; });
    }
    function nearest(t) {
      while (t - rot > 180) t -= 360;
      while (t - rot < -180) t += 360;
      return t;
    }
    function goTo(i) { target = nearest(-i * step); lastInteract = performance.now(); }
    const next = () => { target = Math.round(target / step) * step - step; lastInteract = performance.now(); };
    const prev = () => { target = Math.round(target / step) * step + step; lastInteract = performance.now(); };

    function setActive(i) {
      if (i === active) return;
      active = i;
      const a = ARTWORK[i];
      caption.innerHTML = '<b>' + esc(a.title) + '</b>' + esc(a.text);
    }

    function render() {
      ring.style.transform = 'translateZ(' + (-radius) + 'px) rotateY(' + rot.toFixed(3) + 'deg)';
      items.forEach((it, i) => {
        const rel = ((((i * step + rot) % 360) + 540) % 360) - 180;
        const f = Math.cos((rel * Math.PI) / 180);
        it.style.filter = 'brightness(' + (0.3 + 0.7 * Math.max(0, f)).toFixed(3) + ')';
        it.classList.toggle('is-active', Math.abs(rel) < step / 2);
      });
      setActive(((Math.round(-rot / step) % N) + N) % N);
    }

    stage.addEventListener('pointerdown', (e) => {
      if (e.button !== undefined && e.button !== 0) return;
      dragging = true;
      moved = 0;
      vel = 0;
      lastX = e.clientX;
      lastInteract = performance.now();
    });
    window.addEventListener('pointermove', (e) => {
      if (!dragging) return;
      const dx = e.clientX - lastX;
      lastX = e.clientX;
      moved += Math.abs(dx);
      const k = isMobile ? 0.42 : 0.28;
      rot += dx * k;
      target = rot;
      vel = dx * k;
    }, { passive: true });
    const end = () => {
      if (!dragging) return;
      dragging = false;
      target = Math.round((rot + vel * 6) / step) * step;
      lastInteract = performance.now();
      setTimeout(() => { moved = 0; }, 0);
    };
    window.addEventListener('pointerup', end);
    window.addEventListener('pointercancel', end);
    stage.addEventListener('click', (e) => { if (moved > 6) { e.preventDefault(); e.stopPropagation(); } }, true);

    stage.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowRight') { e.preventDefault(); next(); }
      else if (e.key === 'ArrowLeft') { e.preventDefault(); prev(); }
      else if ((e.key === 'Enter' || e.key === ' ') && e.target === stage) { e.preventDefault(); lightbox.open(active); }
    });
    $('#ringNext').addEventListener('click', next);
    $('#ringPrev').addEventListener('click', prev);
    stage.addEventListener('pointerenter', () => { lastInteract = performance.now(); });

    if ('IntersectionObserver' in window) {
      new IntersectionObserver((es) => { inView = es[0].isIntersecting; }).observe(stage);
    } else inView = true;

    measure();
    render();
    window.addEventListener('resize', measure);

    onTick((t, now) => {
      if (!inView && !dragging && Math.abs(target - rot) < 0.01) return;
      if (!dragging) {
        if (inView && !reduceMotion && now - lastInteract > 5000 && now - lastAuto > 3800) {
          lastAuto = now;
          target = Math.round(target / step) * step - step;
        }
        rot = lerp(rot, target, reduceMotion ? 1 : 0.085);
      }
      render();
    });

    /* lightbox */
    const dlg = $('#lightbox');
    const img = $('#lbImg');
    const cap = $('#lbCap');
    let cur = 0;
    const show = (i) => {
      cur = ((i % N) + N) % N;
      const a = ARTWORK[cur];
      img.src = a.src;
      img.alt = a.title;
      cap.innerHTML = '<b>' + esc(a.title) + '</b>' + esc(a.text);
    };
    lightbox.open = (i) => {
      show(i);
      if (typeof dlg.showModal === 'function') dlg.showModal();
      else dlg.setAttribute('open', '');
      doc.body.classList.add('locked');
    };
    const close = () => { if (typeof dlg.close === 'function') dlg.close(); else dlg.removeAttribute('open'); };
    dlg.addEventListener('close', () => {
      doc.body.classList.remove('locked');
      goTo(cur);
    });
    $('#lbClose').addEventListener('click', close);
    $('#lbPrev').addEventListener('click', () => show(cur - 1));
    $('#lbNext').addEventListener('click', () => show(cur + 1));
    dlg.addEventListener('click', (e) => { if (e.target === dlg) close(); });
    dlg.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowRight') show(cur + 1);
      if (e.key === 'ArrowLeft') show(cur - 1);
    });
    let sx = null;
    dlg.addEventListener('pointerdown', (e) => { sx = e.clientX; });
    dlg.addEventListener('pointerup', (e) => {
      if (sx === null) return;
      const dx = e.clientX - sx;
      sx = null;
      if (Math.abs(dx) > 50) show(cur + (dx < 0 ? 1 : -1));
    });
  });

  /* =========================================================
     BOOKING FORM -> WhatsApp
     ========================================================= */
  safe('form', () => {
    const form = $('#bookForm');
    const err = $('#formErr');
    const nameField = $('#fName');
    const prettyDate = (v) => {
      const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(v || '');
      if (!m) return v;
      const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
      return Number(m[3]) + ' ' + months[Number(m[2]) - 1] + ' ' + m[1];
    };
    nameField.addEventListener('input', () => {
      err.hidden = true;
      nameField.closest('.field').classList.remove('is-error');
    });
    form.addEventListener('submit', (e) => {
      e.preventDefault();
      const f = new FormData(form);
      const name = String(f.get('name') || '').trim();
      if (!name) {
        err.hidden = false;
        nameField.closest('.field').classList.add('is-error');
        nameField.focus();
        return;
      }
      err.hidden = true;
      nameField.closest('.field').classList.remove('is-error');
      const lineup = String(f.get('lineup') || '').trim();
      const type = String(f.get('type') || '').trim();
      const date = prettyDate(String(f.get('date') || '').trim());
      const city = String(f.get('city') || '').trim();
      const msg = String(f.get('msg') || '').trim();
      const lines = ['Hi Hritik, booking enquiry for HRIVIBE.', '', 'Name: ' + name, 'Line-up: ' + (lineup || 'not sure yet'), 'Event: ' + type];
      if (date) lines.push('Date: ' + date);
      if (city) lines.push('City / venue: ' + city);
      if (msg) lines.push('Details: ' + msg);
      lines.push('', '(sent from the HRIVIBE website)');
      const url = 'https://wa.me/' + PHONE + '?text=' + encodeURIComponent(lines.join('\n'));
      // Keep a central record too (Netlify Function -> Blobs). Fire-and-forget: WhatsApp opens
      // either way, and keepalive lets the request finish even if this tab navigates away.
      if (!isFile) {
        try {
          fetch('/api/booking', {
            method: 'POST',
            headers: { 'content-type': 'application/json' },
            keepalive: true,
            body: JSON.stringify({
              name, lineup, type, city, msg,
              date: String(f.get('date') || '').trim(),
              website: String(f.get('website') || ''),
            }),
          }).catch(() => {});
        } catch (x) { /* never block the WhatsApp hand-off */ }
      }
      const w = window.open(url, '_blank');
      if (w) { try { w.opener = null; } catch (x) { /* ignore */ } } else { location.href = url; }
    });
  });

  /* =========================================================
     THREE.JS SCENE
     ========================================================= */
  const VERT = /* glsl */`
    varying vec2 vUv;
    void main() {
      vUv = uv;
      gl_Position = vec4(position.xy * 2.0, 0.0, 1.0);
    }
  `;

  const FRAG = /* glsl */`
    precision highp float;
    uniform sampler2D uVideo;
    uniform float uVidMix;
    uniform float uTime;
    uniform float uAudio;
    uniform float uFade;
    uniform float uDpr;
    uniform float uVidAspect;
    uniform vec2 uRes;
    uniform vec2 uMouse;
    varying vec2 vUv;

    float hash(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
    float noise(vec2 p) {
      vec2 i = floor(p), f = fract(p);
      vec2 u = f * f * (3.0 - 2.0 * f);
      return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), u.x),
                 mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), u.x), u.y);
    }
    float fbm(vec2 p) {
      float v = 0.0, a = 0.5;
      for (int i = 0; i < 5; i++) { v += a * noise(p); p *= 2.03; a *= 0.5; }
      return v;
    }
    vec2 coverUv(vec2 uv) {
      float pa = uRes.x / uRes.y;
      vec2 s = pa > uVidAspect ? vec2(1.0, uVidAspect / pa) : vec2(pa / uVidAspect, 1.0);
      float c = clamp(0.64, s.y * 0.5, 1.0 - s.y * 0.5);
      return vec2((uv.x - 0.5) * s.x + 0.5, (uv.y - 0.5) * s.y + c);
    }
    void main() {
      vec2 frag = gl_FragCoord.xy;
      float cell = 7.0 * uDpr;
      float ca = 0.70710678;
      mat2 R  = mat2(ca, -ca, ca, ca);
      mat2 Ri = mat2(ca, ca, -ca, ca);
      vec2 p = R * frag;
      vec2 id = floor(p / cell);
      vec2 cc = (id + 0.5) * cell;
      vec2 local = p - cc;
      vec2 cUv = (Ri * cc) / uRes;

      vec2 d = cUv - uMouse;
      d.x *= uRes.x / uRes.y;
      float md = length(d);
      cUv += (d / max(md, 1e-4)) * sin(md * 30.0 - uTime * 5.0) * 0.006 * smoothstep(0.3, 0.0, md);

      float smoke = fbm(cUv * vec2(uRes.x / uRes.y, 1.0) * 2.4 + vec2(uTime * 0.03, -uTime * 0.06));
      smoke = smoothstep(0.35, 0.85, smoke) * 0.75;
      vec3 vc = texture2D(uVideo, coverUv(cUv)).rgb;
      float l = mix(smoke, dot(vc, vec3(0.299, 0.587, 0.114)), uVidMix);
      l = smoothstep(0.18, 0.98, l);
      float r = sqrt(l) * 0.6 * cell;
      float aa = 0.9 * uDpr;
      float dB = 1.0 - smoothstep(r - aa, r + aa * 0.6, length(local));
      vec2 o = vec2(1.0, 0.45) * uDpr * (0.5 + uAudio * 1.6);
      float dP = 1.0 - smoothstep(r - aa, r + aa * 0.6, length(local - o));
      float dG = 1.0 - smoothstep(r - aa, r + aa * 0.6, length(local + o));

      vec3 bone = vec3(0.937, 0.906, 0.851);
      vec3 pink = vec3(0.88, 0.28, 0.18);   // Hrivibe ember
      vec3 acid = vec3(0.94, 0.82, 0.29);   // Raat Humaari gold
      float wP = dP * (1.0 - dB) * 0.7;
      float wG = dG * (1.0 - dB) * 0.55;
      float a = dB + wP + wG;
      vec3 col = (bone * dB + pink * wP + acid * wG) / max(a, 1e-4);

      vec2 q = vUv - 0.5;
      float vig = smoothstep(0.85, 0.15, length(q * vec2(1.0, 1.25)));
      float alpha = clamp(a, 0.0, 1.0) * uFade * (0.08 + 0.2 * vig) * (0.9 + uAudio * 0.2);
      gl_FragColor = vec4(col, alpha);
    }
  `;

  async function initGL() {
    if (!window.WebGLRenderingContext) return;
    const canvas = $('#gl');
    let THREE;
    try {
      THREE = await import('https://cdn.jsdelivr.net/npm/three@0.160.0/build/three.module.js');
    } catch (e) {
      console.warn('[hrivibe] three.js failed to load, using fallback logo', e);
      return;
    }

    let renderer;
    try {
      renderer = new THREE.WebGLRenderer({ canvas, antialias: !isMobile, alpha: true, powerPreference: 'high-performance' });
    } catch (e) {
      console.warn('[hrivibe] WebGL unavailable', e);
      return;
    }
    const dpr = Math.min(window.devicePixelRatio || 1, isMobile ? 1.5 : 2);
    renderer.setPixelRatio(dpr);
    renderer.setClearColor(0x000000, 0);
    renderer.outputColorSpace = THREE.SRGBColorSpace;

    const scene = new THREE.Scene();
    const camera = new THREE.PerspectiveCamera(35, 1, 0.1, 100);
    camera.position.set(0, 0, 10);

    /* halftone video field (fullscreen quad) */
    const uniforms = {
      uVideo: { value: null },
      uVidMix: { value: 0 },
      uTime: { value: 0 },
      uAudio: { value: 0 },
      uFade: { value: 1 },
      uDpr: { value: dpr },
      uVidAspect: { value: 672 / 1032 },
      uRes: { value: new THREE.Vector2(1, 1) },
      uMouse: { value: new THREE.Vector2(0.5, 0.5) },
    };
    let videoTex = null;
    if (!isFile) {
      videoTex = new THREE.VideoTexture(video);
      videoTex.minFilter = THREE.LinearFilter;
      videoTex.magFilter = THREE.LinearFilter;
      videoTex.generateMipmaps = false;
      uniforms.uVideo.value = videoTex;
    }
    const bg = new THREE.Mesh(
      new THREE.PlaneGeometry(1, 1),
      new THREE.ShaderMaterial({ uniforms, vertexShader: VERT, fragmentShader: FRAG, transparent: true, depthWrite: false, depthTest: false })
    );
    bg.frustumCulled = false;
    bg.renderOrder = -10;
    scene.add(bg);

    /* lights: coloured ones sit level with the blocks so they mostly rim the black sides */
    scene.add(new THREE.AmbientLight(0xffffff, 1.1));
    const key = new THREE.DirectionalLight(0xfff3e4, 2.2);
    key.position.set(-2, 3, 7);
    scene.add(key);
    const pinkL = new THREE.PointLight(0xe0482f, 12, 0, 2);
    pinkL.position.set(-5.5, 2, 0.4);
    scene.add(pinkL);
    const acidL = new THREE.PointLight(0xf0d24a, 10, 0, 2);
    acidL.position.set(5.5, -2, 0.4);
    scene.add(acidL);

    /* stamp letter blocks */
    const loader = new THREE.TextureLoader();
    const aniso = Math.min(8, renderer.capabilities.getMaxAnisotropy());
    const loadTex = (url) => new Promise((res) => {
      loader.load(url, (t) => { t.colorSpace = THREE.SRGBColorSpace; t.anisotropy = aniso; res(t); }, undefined, () => res(null));
    });
    const names = ['h', 'r', 'i1', 'v', 'i2', 'b', 'e'];
    const texes = await Promise.all(names.map((n) => loadTex('assets/img/letters/' + n + '.png')));

    const BW = 1, BH = 640 / 340, BD = 0.34, GAP = 0.08, ROWGAP = 0.12;
    const geo = new THREE.BoxGeometry(BW, BH, BD);
    const sideMat = new THREE.MeshStandardMaterial({ color: 0x0d0d0e, roughness: 0.32, metalness: 0.65 });
    const group = new THREE.Group();
    scene.add(group);

    const blocks = texes.map((tex) => {
      const front = new THREE.MeshStandardMaterial({ map: tex, color: tex ? 0xffffff : 0xefe7d9, roughness: 0.78, metalness: 0.04 });
      let backMat = sideMat;
      if (tex) {
        const bt = tex.clone();
        bt.wrapS = THREE.RepeatWrapping;
        bt.repeat.x = -1;
        bt.needsUpdate = true;
        backMat = new THREE.MeshStandardMaterial({ map: bt, color: 0x9a948a, roughness: 0.8, metalness: 0.05 });
      }
      const m = new THREE.Mesh(geo, [sideMat, sideMat, sideMat, sideMat, front, backMat]);
      group.add(m);
      return m;
    });

    const rnd = (a, b) => a + Math.random() * (b - a);
    const boomDir = blocks.map((_, i) => ({
      x: (i - 3) * rnd(0.4, 0.9) + rnd(-0.4, 0.4),
      y: rnd(0.4, 1.6),
      z: rnd(1.2, 3.2),
      rx: rnd(-2, 2), ry: rnd(-2.5, 2.5), rz: rnd(-1, 1),
    }));
    const spin = blocks.map(() => ({ cur: 0, target: 0 }));
    let bases = [];
    let logoW = 1, logoH = 1;
    const portraitMQ = { matches: false }; // one row everywhere so the first screen has room for the releases

    function layout() {
      const two = portraitMQ.matches;
      bases = [];
      if (!two) {
        logoW = 7 * BW + 6 * GAP;
        logoH = BH;
        for (let i = 0; i < 7; i++) bases.push({ x: -logoW / 2 + BW / 2 + i * (BW + GAP), y: 0 });
      } else {
        const w1 = 3 * BW + 2 * GAP;
        const w2 = 4 * BW + 3 * GAP;
        logoW = w2;
        logoH = 2 * BH + ROWGAP;
        const y1 = (BH + ROWGAP) / 2;
        for (let i = 0; i < 3; i++) bases.push({ x: -w1 / 2 + BW / 2 + i * (BW + GAP), y: y1 });
        for (let i = 0; i < 4; i++) bases.push({ x: -w2 / 2 + BW / 2 + i * (BW + GAP), y: -y1 });
      }
    }
    layout();
    if (portraitMQ.addEventListener) portraitMQ.addEventListener('change', layout);

    /* dust particles */
    const PN = isMobile ? 240 : 620;
    const ppos = new Float32Array(PN * 3);
    const pspd = new Float32Array(PN);
    for (let i = 0; i < PN; i++) {
      ppos[i * 3] = rnd(-14, 14);
      ppos[i * 3 + 1] = rnd(-9, 9);
      ppos[i * 3 + 2] = rnd(-9, 3);
      pspd[i] = rnd(0.002, 0.009);
    }
    const pgeo = new THREE.BufferGeometry();
    pgeo.setAttribute('position', new THREE.BufferAttribute(ppos, 3));
    const sc = doc.createElement('canvas');
    sc.width = sc.height = 64;
    const sctx = sc.getContext('2d');
    const grd = sctx.createRadialGradient(32, 32, 0, 32, 32, 32);
    grd.addColorStop(0, 'rgba(255,255,255,1)');
    grd.addColorStop(0.35, 'rgba(255,255,255,.55)');
    grd.addColorStop(1, 'rgba(255,255,255,0)');
    sctx.fillStyle = grd;
    sctx.fillRect(0, 0, 64, 64);
    const sprite = new THREE.CanvasTexture(sc);
    const pmat = new THREE.PointsMaterial({
      size: isMobile ? 0.09 : 0.07, map: sprite, color: 0xefe7d9, transparent: true, opacity: 0.5,
      depthWrite: false, blending: THREE.AdditiveBlending, sizeAttenuation: true,
    });
    const dust = new THREE.Points(pgeo, pmat);
    scene.add(dust);

    /* sizing */
    const slot = $('#logoSlot');
    let W = 0, H = 0;
    function resizeIfNeeded() {
      const w = canvas.clientWidth || window.innerWidth;
      const h = canvas.clientHeight || window.innerHeight;
      if (w === W && h === H) return;
      W = w; H = h;
      renderer.setSize(W, H, false);
      camera.aspect = W / H;
      camera.updateProjectionMatrix();
      const db = renderer.getDrawingBufferSize(new THREE.Vector2());
      uniforms.uRes.value.copy(db);
      uniforms.uDpr.value = renderer.getPixelRatio();
    }

    const visH = () => 2 * Math.tan(THREE.MathUtils.degToRad(camera.fov / 2)) * camera.position.z;
    function fitToSlot() {
      const r = slot.getBoundingClientRect();
      const vh = visH();
      const vw = vh * camera.aspect;
      const k = vh / H;
      // headroom: the blocks pump forward on the beat and perspective makes them look bigger
      const margin = portraitMQ.matches ? 0.86 : 0.92;
      const s = Math.min((r.width * k) / logoW, (r.height * k) / logoH) * margin;
      group.scale.setScalar(s);
      group.position.x = ((r.left + r.width / 2) / W - 0.5) * vw;
      group.position.y = -((r.top + r.height / 2) / H - 0.5) * vh;
    }

    /* tap a letter to spin it */
    const ray = new THREE.Raycaster();
    const ndc = new THREE.Vector2();
    window.addEventListener('pointerdown', (e) => {
      if (!group.visible || e.target.closest('a, button, input, select, textarea, label, dialog')) return;
      ndc.set((e.clientX / W) * 2 - 1, -(e.clientY / H) * 2 + 1);
      ray.setFromCamera(ndc, camera);
      const hit = ray.intersectObjects(blocks, false)[0];
      if (hit) {
        spin[blocks.indexOf(hit.object)].target += Math.PI * 2;
        pinkL.intensity = 120;
      }
    });

    let glAlive = true;
    let ready = false;
    let introStart = 0;
    // Opened by double-click (file://): browsers refuse to upload local images to WebGL,
    // so keep the flat logo and only run the halftone smoke + dust.
    const lettersOK = !isFile;
    group.visible = lettersOK;
    canvas.addEventListener('webglcontextlost', (e) => { e.preventDefault(); glAlive = false; root.classList.remove('gl-ready'); });

    resizeIfNeeded();
    renderer.compile(scene, camera);

    onTick((t, now) => {
      if (!glAlive) return;
      resizeIfNeeded();

      const m = state.mouse;
      const tx = finePointer ? m.x : Math.sin(t * 0.35) * 0.35;
      const ty = finePointer ? m.y : Math.cos(t * 0.28) * 0.2;
      m.sx = lerp(m.sx, tx, 0.06);
      m.sy = lerp(m.sy, ty, 0.06);
      m.su = lerp(m.su, finePointer ? m.u : 0.5 + tx * 0.3, 0.08);
      m.sv = lerp(m.sv, finePointer ? m.v : 0.5 + ty * 0.3, 0.08);

      const sy = state.scrollY;
      const sr = slot.getBoundingClientRect();
      // 0 while the logo sits in the lower part of the screen, 1 once it has scrolled well past the top
      const heroP = clamp((H * 0.3 - sr.top) / (H * 0.9), 0, 1);
      const slotOnScreen = sr.top < H && sr.bottom > -H * 0.5;

      // the live video shows in the halftone field only while it is playing
      const vOn = videoTex && !video.paused && video.readyState >= 2 ? 1 : 0;
      uniforms.uVidMix.value = lerp(uniforms.uVidMix.value, vOn, 0.03);
      uniforms.uTime.value = t;
      // smoothed: the full-screen dots breathe with the music instead of flickering every frame
      uniforms.uAudio.value = lerp(uniforms.uAudio.value, audio.level, 0.06);
      uniforms.uFade.value = lerp(1, 0.35, clamp(sy / (H * 1.2), 0, 1));
      uniforms.uMouse.value.set(m.su, m.sv);

      if (lettersOK) {
        group.visible = slotOnScreen && heroP < 0.999;
        if (!introStart && sr.top < H * 0.85) introStart = now;
        fitToSlot();
        const boom = reduceMotion ? 0 : heroP * heroP * 7;
        const since = now - introStart;
        for (let i = 0; i < blocks.length; i++) {
          const b = blocks[i];
          const base = bases[i];
          const d = boomDir[i];
          const band = audio.bands[i];
          const it = reduceMotion ? 1 : clamp((since - 150 - i * 85) / 1300, 0, 1);
          const e = 1 - Math.pow(1 - it, 4);
          const fl = reduceMotion ? 0 : Math.sin(t * 1.3 + i * 0.7) * 0.06;
          spin[i].cur = lerp(spin[i].cur, spin[i].target, 0.07);

          b.position.set(
            base.x + d.x * boom,
            base.y + fl + d.y * boom,
            (1 - e) * -26 + band * 0.5 + d.z * boom
          );
          b.rotation.set(
            m.sy * 0.3 + Math.cos(t * 0.9 + i) * 0.05 + (1 - e) * Math.PI * 1.6 + spin[i].cur + d.rx * boom * 0.3,
            m.sx * 0.5 + Math.sin(t * 0.7 + i * 0.5) * 0.1 + d.ry * boom * 0.3,
            d.rz * boom * 0.2
          );
          const s = 1 + band * 0.07;
          b.scale.set(s, s, 1 + band * 2.4);
        }
      }

      pinkL.intensity = lerp(pinkL.intensity, 12 + audio.bands[0] * 70, 0.2);
      acidL.intensity = lerp(acidL.intensity, 10 + audio.bands[4] * 60, 0.2);
      pinkL.position.x = -5.5 + m.sx * 2;
      acidL.position.y = -2 - m.sy * 2;

      const pa = pgeo.attributes.position.array;
      const lift = 1 + audio.level * 4;
      for (let i = 0; i < PN; i++) {
        let y = pa[i * 3 + 1] + pspd[i] * lift;
        if (y > 9) y = -9;
        pa[i * 3 + 1] = y;
      }
      pgeo.attributes.position.needsUpdate = true;
      dust.rotation.y = m.sx * 0.08;
      dust.rotation.x = -m.sy * 0.05;
      dust.position.y = sy * 0.0015;

      renderer.render(scene, camera);

      if (!ready) {
        ready = true;
        if (lettersOK) root.classList.add('gl-ready');
      }
    });
  }

  /* =========================================================
     MAIN LOOP
     ========================================================= */
  window.addEventListener('resize', () => {
    state.vw = window.innerWidth;
    state.vh = window.innerHeight;
  }, { passive: true });

  const t0 = performance.now();
  function frame(now) {
    const t = (now - t0) / 1000;
    for (let i = 0; i < tickers.length; i++) {
      try { tickers[i](t, now); } catch (e) { console.warn('[hrivibe] tick error', e); tickers.splice(i, 1); i--; }
    }
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);

  initGL().catch((e) => console.warn('[hrivibe] GL init failed', e));
})();
