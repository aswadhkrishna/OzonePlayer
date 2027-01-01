/**
 * Ozone Player — Flagship Website Controller
 * Warm Obsidian · Warm Ivory · Ozone Lime (#C8FF3D)
 */

(function () {
  'use strict';

  const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches;

  initMobileNav();
  initMastheadAndProgress();
  initScrollReveals();
  initCustomCursor();
  initAmbientCanvas();
  initPhoneTilt();
  initDualPlayConsole();
  initAcousticLab();
  initShowcaseFilters();
  initLightbox();
  initFaqAccordion();
  fetchGitHubMeta();

  function initMobileNav() {
    const toggle = document.getElementById('menu-toggle');
    const drawer = document.getElementById('mobile-nav');
    if (!toggle || !drawer) return;

    toggle.addEventListener('click', () => {
      const open = toggle.getAttribute('aria-expanded') === 'true';
      toggle.setAttribute('aria-expanded', String(!open));
      drawer.hidden = open;
    });

    drawer.querySelectorAll('a').forEach((link) => {
      link.addEventListener('click', () => {
        toggle.setAttribute('aria-expanded', 'false');
        drawer.hidden = true;
      });
    });
  }

  function initMastheadAndProgress() {
    const masthead = document.getElementById('masthead');
    const bar = document.getElementById('scroll-progress');
    if (!masthead && !bar) return;

    function update() {
      const y = window.scrollY || 0;
      if (masthead) masthead.classList.toggle('scrolled', y > 24);
      if (bar) {
        const docH = document.documentElement.scrollHeight - window.innerHeight;
        const pct = docH > 0 ? Math.min(100, Math.max(0, (y / docH) * 100)) : 0;
        bar.style.width = `${pct.toFixed(2)}%`;
      }
    }

    update();
    window.addEventListener('scroll', update, { passive: true });
    window.addEventListener('resize', update, { passive: true });
  }

  function initScrollReveals() {
    const items = document.querySelectorAll('.reveal');
    if (!items.length) return;
    if (reducedMotion || !('IntersectionObserver' in window)) {
      items.forEach((el) => el.classList.add('in-view'));
      return;
    }

    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add('in-view');
            observer.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.12, rootMargin: '0px 0px -30px 0px' }
    );

    items.forEach((el) => observer.observe(el));
  }

  function initCustomCursor() {
    const dot = document.getElementById('cursor-dot');
    const ring = document.getElementById('cursor-ring');
    if (!dot || !ring || reducedMotion) return;
    if (!window.matchMedia('(hover: hover) and (pointer: fine)').matches) return;

    let mx = window.innerWidth / 2;
    let my = window.innerHeight / 2;
    let rx = mx;
    let ry = my;
    let shown = false;

    window.addEventListener('mousemove', (e) => {
      mx = e.clientX;
      my = e.clientY;
      dot.style.left = `${mx}px`;
      dot.style.top = `${my}px`;
      if (!shown) {
        shown = true;
        dot.style.opacity = '1';
        ring.style.opacity = '1';
      }
    }, { passive: true });

    document.addEventListener('mouseover', (e) => {
      if (e.target.closest('a, button, input, summary, .bento-card, .shot-card')) {
        ring.classList.add('hovering');
      }
    });
    document.addEventListener('mouseout', (e) => {
      if (e.target.closest('a, button, input, summary, .bento-card, .shot-card')) {
        ring.classList.remove('hovering');
      }
    });

    function loop() {
      rx += (mx - rx) * 0.16;
      ry += (my - ry) * 0.16;
      ring.style.left = `${rx}px`;
      ring.style.top = `${ry}px`;
      requestAnimationFrame(loop);
    }
    requestAnimationFrame(loop);
  }

  function initAmbientCanvas() {
    const canvas = document.getElementById('stage-canvas');
    if (!canvas || reducedMotion) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    let w = (canvas.width = window.innerWidth);
    let h = (canvas.height = window.innerHeight);

    window.addEventListener('resize', () => {
      w = canvas.width = window.innerWidth;
      h = canvas.height = window.innerHeight;
    }, { passive: true });

    const count = Math.min(34, Math.max(16, Math.floor(w / 46)));
    const dots = Array.from({ length: count }, (_, i) => ({
      x: Math.random() * w,
      y: Math.random() * h,
      vx: (Math.random() - 0.5) * 0.22,
      vy: (Math.random() - 0.5) * 0.22,
      r: Math.random() * 1.4 + 0.6,
      alpha: Math.random() * 0.18 + 0.05,
      lime: i % 5 === 0,
    }));

    function draw() {
      ctx.clearRect(0, 0, w, h);
      for (let i = 0; i < dots.length; i++) {
        const d = dots[i];
        d.x = (d.x + d.vx + w) % w;
        d.y = (d.y + d.vy + h) % h;
        ctx.beginPath();
        ctx.arc(d.x, d.y, d.r, 0, Math.PI * 2);
        ctx.fillStyle = d.lime
          ? `rgba(200, 255, 61, ${d.alpha * 1.35})`
          : `rgba(245, 241, 235, ${d.alpha})`;
        ctx.fill();
      }
      requestAnimationFrame(draw);
    }
    requestAnimationFrame(draw);
  }

  function initPhoneTilt() {
    const rig = document.getElementById('phone-rig');
    if (!rig || reducedMotion || !window.matchMedia('(hover: hover)').matches) return;

    let tx = 0;
    let ty = 0;
    let cx = 0;
    let cy = 0;

    window.addEventListener('mousemove', (e) => {
      tx = -((e.clientY / window.innerHeight) - 0.5) * 9;
      ty = ((e.clientX / window.innerWidth) - 0.5) * 11;
    }, { passive: true });

    window.addEventListener('mouseleave', () => {
      tx = 0;
      ty = 0;
    });

    function frame() {
      cx += (tx - cx) * 0.08;
      cy += (ty - cy) * 0.08;
      rig.style.transform = `perspective(1200px) rotateX(${cx.toFixed(2)}deg) rotateY(${cy.toFixed(2)}deg)`;
      requestAnimationFrame(frame);
    }
    requestAnimationFrame(frame);
  }

  function initDualPlayConsole() {
    const fader = document.getElementById('master-fader');
    const label = document.getElementById('fader-label');
    const deckA = document.getElementById('deck-panel-a');
    const deckB = document.getElementById('deck-panel-b');
    const meterA = document.getElementById('meter-fill-a');
    const meterB = document.getElementById('meter-fill-b');
    if (!fader || !label || !meterA || !meterB) return;

    let pctA = 100;
    let pctB = 0;

    function update(val) {
      const n = parseInt(val, 10) || 0;
      pctA = 100 - n;
      pctB = n;

      if (n === 0) label.textContent = 'DECK A: 100% | DECK B: 0% (CH A ISOLATED)';
      else if (n === 100) label.textContent = 'DECK A: 0% | DECK B: 100% (CH B ISOLATED)';
      else if (n >= 46 && n <= 54) label.textContent = `DECK A: ${pctA}% | DECK B: ${pctB}% (DUAL SPLIT STEREO)`;
      else label.textContent = `DECK A: ${pctA}% | DECK B: ${pctB}%`;

      deckA?.classList.toggle('active', n <= 65);
      deckB?.classList.toggle('active', n >= 35);
    }

    fader.addEventListener('input', (e) => update(e.target.value));
    update(fader.value);

    function flutter() {
      const jA = (Math.random() - 0.5) * 9;
      const jB = (Math.random() - 0.5) * 9;
      const liveA = pctA > 0 ? Math.max(4, Math.min(100, pctA + jA)) : 0;
      const liveB = pctB > 0 ? Math.max(4, Math.min(100, pctB + jB)) : 0;
      meterA.style.width = `${liveA.toFixed(1)}%`;
      meterB.style.width = `${liveB.toFixed(1)}%`;
      setTimeout(flutter, 130);
    }
    flutter();
  }

  function initAcousticLab() {
    const tabs = document.querySelectorAll('.lab-tab');
    const canvas = document.getElementById('spectrogram-canvas');
    const hzEl = document.getElementById('spec-hz');
    const bandEl = document.getElementById('spec-band');
    const dynEl = document.getElementById('spec-dynamic');
    if (!canvas || !tabs.length) return;
    const ctx = canvas.getContext('2d');
    if (!ctx) return;

    const specs = {
      '128': {
        hz: '44,100 Hz / 16-Bit Lossy',
        band: '20 Hz – 16,000 Hz (Hard Cutoff)',
        dyn: '~65 dB Compressed Range',
        cutoff: 0.36,
        noise: 0.14,
      },
      '320': {
        hz: '44,100 Hz / 16-Bit AAC',
        band: '20 Hz – 20,000 Hz (Streaming Cap)',
        dyn: '~96 dB Dynamic Range',
        cutoff: 0.58,
        noise: 0.05,
      },
      '1411': {
        hz: '96,000 Hz / 24-Bit PCM',
        band: '20 Hz – 48,000 Hz (Uncapped)',
        dyn: '> 120 dB Studio Headroom',
        cutoff: 1.0,
        noise: 0,
      },
    };

    let mode = '1411';

    tabs.forEach((tab) => {
      tab.addEventListener('click', () => {
        tabs.forEach((t) => {
          t.classList.remove('active');
          t.setAttribute('aria-selected', 'false');
        });
        tab.classList.add('active');
        tab.setAttribute('aria-selected', 'true');
        mode = tab.getAttribute('data-mode') || '1411';
        const s = specs[mode];
        if (s) {
          if (hzEl) hzEl.textContent = s.hz;
          if (bandEl) bandEl.textContent = s.band;
          if (dynEl) dynEl.textContent = s.dyn;
        }
      });
    });

    const bars = 68;
    let t = 0;

    function render() {
      if (!reducedMotion) t += 0.036;
      const w = canvas.width;
      const h = canvas.height;
      const s = specs[mode] || specs['1411'];

      ctx.fillStyle = '#0A0807';
      ctx.fillRect(0, 0, w, h);

      // Subtle reference grid
      ctx.strokeStyle = 'rgba(255, 255, 255, 0.05)';
      ctx.lineWidth = 1;
      for (let y = 36; y < h; y += 44) {
        ctx.beginPath();
        ctx.moveTo(0, y);
        ctx.lineTo(w, y);
        ctx.stroke();
      }

      const padX = 24;
      const step = (w - padX * 2) / bars;

      for (let i = 0; i < bars; i++) {
        const freq = i / bars;
        let amp = 0;
        if (freq <= s.cutoff) {
          const wave = Math.sin(t + i * 0.21) * 0.34 + Math.cos(t * 0.72 + i * 0.09) * 0.3 + 0.56;
          const roll = 1 - Math.pow(freq, 1.35) * 0.52;
          amp = Math.max(0.08, wave * roll + (Math.random() - 0.5) * s.noise);
        } else {
          amp = 0.025 + Math.random() * 0.02;
        }

        const bh = Math.max(4, Math.min(h - 30, amp * (h - 38)));
        const x = padX + i * step;
        const y = h - 14 - bh;

        const g = ctx.createLinearGradient(0, y, 0, h - 14);
        if (freq > s.cutoff) {
          g.addColorStop(0, 'rgba(239, 68, 68, 0.65)');
          g.addColorStop(1, 'rgba(239, 68, 68, 0.08)');
        } else {
          g.addColorStop(0, '#F5F1EB');
          g.addColorStop(0.24, '#C8FF3D');
          g.addColorStop(1, 'rgba(200, 255, 61, 0.08)');
        }

        ctx.fillStyle = g;
        ctx.fillRect(x, y, Math.max(2, step - 3), bh);
      }

      // Cutoff marker line when lossy
      if (s.cutoff < 1) {
        const cx = padX + s.cutoff * (w - padX * 2);
        ctx.strokeStyle = 'rgba(239, 68, 68, 0.75)';
        ctx.setLineDash([5, 6]);
        ctx.beginPath();
        ctx.moveTo(cx, 12);
        ctx.lineTo(cx, h - 12);
        ctx.stroke();
        ctx.setLineDash([]);
      }

      if (!reducedMotion) requestAnimationFrame(render);
    }
    render();
  }

  function initShowcaseFilters() {
    const btns = document.querySelectorAll('.filter-btn');
    const cards = document.querySelectorAll('.shot-card');
    if (!btns.length || !cards.length) return;

    btns.forEach((btn) => {
      btn.addEventListener('click', () => {
        btns.forEach((b) => b.classList.remove('active'));
        btn.classList.add('active');
        const filter = btn.getAttribute('data-filter') || 'all';
        cards.forEach((card) => {
          const match = filter === 'all' || card.getAttribute('data-category') === filter;
          card.classList.toggle('hidden', !match);
        });
      });
    });
  }

  function initLightbox() {
    const box = document.getElementById('lightbox');
    const img = document.getElementById('lightbox-img');
    const title = document.getElementById('lightbox-title');
    const sub = document.getElementById('lightbox-sub');
    const closeBtn = document.getElementById('lightbox-close');
    const closeBg = document.getElementById('lightbox-close-bg');
    if (!box || !img) return;

    function open(card) {
      const srcImg = card.querySelector('img');
      if (!srcImg) return;
      img.src = srcImg.src;
      img.alt = srcImg.alt;
      if (title) title.textContent = card.getAttribute('data-title') || '';
      if (sub) sub.textContent = card.getAttribute('data-sub') || '';
      box.hidden = false;
      document.body.style.overflow = 'hidden';
      closeBtn?.focus();
    }

    function close() {
      box.hidden = true;
      document.body.style.overflow = '';
    }

    document.querySelectorAll('.shot-card .shot-frame-btn').forEach((btn) => {
      btn.addEventListener('click', () => open(btn.closest('.shot-card')));
    });

    closeBtn?.addEventListener('click', close);
    closeBg?.addEventListener('click', close);
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && !box.hidden) close();
    });
  }

  function initFaqAccordion() {
    const list = document.querySelector('#faq .faq-list');
    if (!list) return;

    function revealWords(item) {
      const p = item.querySelector('.faq-answer p');
      if (!p || reducedMotion) return;
      const full = p.dataset.fullText || p.textContent.trim();
      p.dataset.fullText = full;
      p.replaceChildren();
      let idx = 0;
      full.split(/(\s+)/).forEach((part) => {
        if (!part.trim()) {
          p.appendChild(document.createTextNode(part));
          return;
        }
        const span = document.createElement('span');
        span.className = 'faq-word';
        span.textContent = part;
        span.style.animationDelay = `${Math.min(idx * 24, 900)}ms`;
        p.appendChild(span);
        idx++;
      });
    }

    list.addEventListener('toggle', (e) => {
      const cur = e.target;
      if (!(cur instanceof HTMLDetailsElement) || !cur.open) return;
      list.querySelectorAll('details.faq-item[open]').forEach((other) => {
        if (other !== cur) other.open = false;
      });
      revealWords(cur);
    }, true);
  }

  function fetchGitHubMeta() {
    const starEl = document.getElementById('star-count-text');
    const verEl = document.getElementById('hero-version-tag');
    const relMeta = document.getElementById('release-meta');
    const dlMeta = document.getElementById('download-meta');

    fetch('https://api.github.com/repos/aswadhkrishna/OzonePlayer')
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data && typeof data.stargazers_count === 'number' && starEl) {
          starEl.textContent = `★ ${data.stargazers_count}`;
        }
      })
      .catch(() => {});

    fetch('https://api.github.com/repos/aswadhkrishna/OzonePlayer/releases/latest')
      .then((r) => (r.ok ? r.json() : null))
      .then((data) => {
        if (data && data.tag_name) {
          const tag = data.tag_name;
          if (verEl) verEl.textContent = tag;
          if (relMeta) relMeta.textContent = `${tag} · FOSS & GMS · GPLv3`;
          if (dlMeta) dlMeta.textContent = `${tag} · Signed GitHub Release`;
        }
      })
      .catch(() => {});
  }
})();
