// ColAI Theme Probe - Read-only background color sampler for mirroring page canvas behind chrome bars.
// Never mutates the DOM, styles, or layout.
(function() {
  'use strict';

  if (window.top !== window.self) {
    return;
  }

  const NATIVE_APP_ID = 'colai_theme';
  let port = null;
  let lastTopHex = null;
  let lastBottomHex = null;
  let debounceTimer = null;
  let disconnectedPermanently = false;

  function parseRgba(value) {
    if (!value || value === 'transparent') return null;
    const match = value.match(/rgba?\(\s*([\d.]+)\s*[,\s]\s*([\d.]+)\s*[,\s]\s*([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)/i);
    if (!match) return null;
    const r = Math.max(0, Math.min(255, parseFloat(match[1])));
    const g = Math.max(0, Math.min(255, parseFloat(match[2])));
    const b = Math.max(0, Math.min(255, parseFloat(match[3])));
    const a = match[4] !== undefined ? Math.max(0, Math.min(1, parseFloat(match[4]))) : 1;
    if (a <= 0.01) return null;
    return [r, g, b, a];
  }

  function compositeOver(fg, bg) {
    const a = fg[3] + bg[3] * (1 - fg[3]);
    if (a <= 0.001) return [0, 0, 0, 0];
    return [
      (fg[0] * fg[3] + bg[0] * bg[3] * (1 - fg[3])) / a,
      (fg[1] * fg[3] + bg[1] * bg[3] * (1 - fg[3])) / a,
      (fg[2] * fg[3] + bg[2] * bg[3] * (1 - fg[3])) / a,
      a
    ];
  }

  function toHex(rgba) {
    if (!rgba || rgba[3] < 0.1) return null;
    const r = Math.round(rgba[0]).toString(16).padStart(2, '0');
    const g = Math.round(rgba[1]).toString(16).padStart(2, '0');
    const b = Math.round(rgba[2]).toString(16).padStart(2, '0');
    return '#' + r + g + b;
  }

  function getRootFallback() {
    const candidates = [document.body, document.documentElement];
    let acc = null;
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (!el) continue;
      const c = parseRgba(window.getComputedStyle(el).backgroundColor);
      if (c) {
        acc = acc ? compositeOver(acc, c) : c;
        if (acc[3] >= 0.99) return acc;
      }
    }
    const meta = document.querySelector('meta[name="theme-color"]');
    if (meta && meta.content) {
      const direct = parseRgba(meta.content);
      if (direct) return acc ? compositeOver(acc, direct) : direct;
      const hexMatch = meta.content.trim().match(/^#([0-9a-f]{3,8})$/i);
      if (hexMatch) {
        const ctx = document.createElement('canvas').getContext('2d');
        if (ctx) {
          ctx.fillStyle = '#000000';
          ctx.fillStyle = meta.content.trim();
          const parsedHex = ctx.fillStyle.match(/^#([0-9a-f]{6})$/i);
          if (parsedHex) {
            const val = parseInt(parsedHex[1], 16);
            const c = [(val >> 16) & 255, (val >> 8) & 255, val & 255, 1];
            return acc ? compositeOver(acc, c) : c;
          }
        }
      }
    }
    return acc;
  }

  const SKIP_TAGS = new Set([
    'SVG', 'PATH', 'IMG', 'VIDEO', 'CANVAS', 'INPUT', 'TEXTAREA',
    'BUTTON', 'A', 'SPAN', 'P', 'H1', 'H2', 'H3', 'H4', 'H5', 'H6',
    'LABEL', 'SELECT', 'I', 'B', 'STRONG', 'EM', 'CODE'
  ]);

  function sampleEdgePoint(x, y, vw) {
    if (!document.elementsFromPoint) return null;
    const stack = document.elementsFromPoint(x, y);
    let acc = null;
    for (let i = 0; i < stack.length; i++) {
      const el = stack[i];
      if (!el || el.nodeType !== 1) continue;
      if (SKIP_TAGS.has(el.tagName)) continue;

      if (el !== document.documentElement && el !== document.body) {
        const rect = el.getBoundingClientRect();
        // Ignore narrow floating pills, buttons, or side cards so only full-width backgrounds count
        if (rect.width < vw * 0.72) continue;
      }

      const bg = parseRgba(window.getComputedStyle(el).backgroundColor);
      if (!bg) continue;
      acc = acc ? compositeOver(acc, bg) : bg;
      if (acc[3] >= 0.99) break;
    }
    return acc;
  }

  function pickConsensusColor(y, vw, rootFallback) {
    const cLeft = sampleEdgePoint(Math.max(4, vw * 0.06), y, vw);
    const cRight = sampleEdgePoint(Math.min(vw - 4, vw * 0.94), y, vw);
    const cMid = sampleEdgePoint(vw * 0.5, y, vw);

    const resolve = (c) => {
      if (c && c[3] >= 0.98) return c;
      if (c && rootFallback) return compositeOver(c, rootFallback);
      return c || rootFallback;
    };

    const leftHex = toHex(resolve(cLeft));
    const rightHex = toHex(resolve(cRight));
    const midHex = toHex(resolve(cMid));

    if (leftHex && rightHex && leftHex === rightHex) return leftHex;
    if (midHex && rightHex && midHex === rightHex) return rightHex;
    if (leftHex && midHex && leftHex === midHex) return leftHex;
    return rightHex || leftHex || midHex || toHex(rootFallback);
  }

  function reportBackground(force) {
    if (!port || disconnectedPermanently) return;
    try {
      const vw = window.innerWidth || document.documentElement.clientWidth || 0;
      const vh = window.innerHeight || document.documentElement.clientHeight || 0;
      if (vw <= 0 || vh <= 0) return;

      const rootFallback = getRootFallback();
      const topHex = pickConsensusColor(2, vw, rootFallback);
      const bottomHex = pickConsensusColor(Math.max(2, vh - 2), vw, rootFallback);

      if (!force && topHex === lastTopHex && bottomHex === lastBottomHex) {
        return;
      }
      lastTopHex = topHex;
      lastBottomHex = bottomHex;

      port.postMessage({
        type: 'COLAI_PAGE_BG',
        topColor: topHex,
        bottomColor: bottomHex
      });
    } catch (_) {}
  }

  function scheduleReport(delayMs) {
    if (debounceTimer) clearTimeout(debounceTimer);
    debounceTimer = setTimeout(() => reportBackground(false), delayMs || 80);
  }

  function startObservers() {
    const attrConfig = {
      attributes: true,
      attributeFilter: ['class', 'style', 'data-theme', 'data-color-mode', 'data-mode', 'theme']
    };
    try {
      const rootObs = new MutationObserver(() => scheduleReport(100));
      if (document.documentElement) rootObs.observe(document.documentElement, attrConfig);
      if (document.body) rootObs.observe(document.body, attrConfig);

      const head = document.head;
      if (head) {
        const metaObs = new MutationObserver(() => scheduleReport(120));
        metaObs.observe(head, { childList: true, subtree: true, attributes: true, attributeFilter: ['content'] });
      }
    } catch (_) {}

    if (window.matchMedia) {
      try {
        const mq = window.matchMedia('(prefers-color-scheme: dark)');
        if (mq.addEventListener) {
          mq.addEventListener('change', () => scheduleReport(80));
        }
      } catch (_) {}
    }

    window.addEventListener('load', () => scheduleReport(120));
    window.addEventListener('pageshow', () => scheduleReport(120));
    window.addEventListener('popstate', () => scheduleReport(150));
    window.addEventListener('resize', () => scheduleReport(150));
  }

  function connect() {
    if (disconnectedPermanently || port) return;
    try {
      port = browser.runtime.connectNative(NATIVE_APP_ID);
      port.onMessage.addListener((msg) => {
        if (msg && msg.type === 'COLAI_PROBE_THEME') {
          reportBackground(true);
        }
      });
      port.onDisconnect.addListener(() => {
        port = null;
        // If Kotlin never attached a colai_theme delegate (e.g. Arena Mode), stop probing
        disconnectedPermanently = true;
      });

      reportBackground(true);
      setTimeout(() => reportBackground(false), 350);
      setTimeout(() => reportBackground(false), 1000);
      setTimeout(() => reportBackground(false), 2400);
    } catch (_) {
      port = null;
      disconnectedPermanently = true;
    }
  }

  startObservers();
  connect();
})();
