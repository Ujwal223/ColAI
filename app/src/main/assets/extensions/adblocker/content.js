// ColAI Shield - Zero-Reflow Annoyance, Cookie & "Switch/Open in App" Suppressor
(function() {
  'use strict';

  const href = (window.location.href || '').toLowerCase();
  const host = (window.location.hostname || '').toLowerCase();

  // Never interfere with authentication, login, or OAuth flows
  if (
    href.includes('/login') ||
    href.includes('/auth') ||
    href.includes('/signin') ||
    href.includes('/oauth') ||
    href.includes('/callback') ||
    host.includes('accounts.google') ||
    host.includes('appleid.apple') ||
    host.includes('login.live') ||
    host.includes('login.microsoftonline') ||
    host.includes('auth.anthropic')
  ) {
    return;
  }

  const NAG_PHRASES = [
    'switch to app',
    'switch to the app',
    'open in app',
    'open in the app',
    'continue in app',
    'continue in the app',
    'view in app',
    'view in the grok app',
    'open grok',
    'open in chatgpt',
    'get chatgpt app',
    'get the claude app',
    'open claude app',
    'open in gemini',
    'open in perplexity',
    'open in deepseek',
    'open in meta ai',
    'open meta ai',
    'open in lumo',
    'get the app',
    'get our app',
    'get mobile app',
    'use the app',
    'use our app',
    'try the app',
    'better in the app',
    'download the app',
    'download app',
    'install the app',
    'install app'
  ];

  const ACCEPT_COOKIE_PHRASES = new Set([
    'accept all cookies',
    'accept all',
    'accept cookies',
    'allow all cookies',
    'allow all',
    'allow cookies',
    'allow essential and optional cookies',
    'decline optional cookies',
    'refuse non-essential cookies',
    'reject non-essential',
    'reject all',
    'only necessary',
    'accept necessary',
    'accept essential cookies',
    'essential cookies only',
    'use necessary cookies only',
    'save preferences',
    'accept & continue',
    'i agree',
    'got it'
  ]);

  const COOKIE_TEXT_HINTS = [
    'we use cookies',
    'uses cookies',
    'use of cookies',
    'essential cookies',
    'optional cookies',
    'cookie policy',
    'cookie notice',
    'cookie preferences',
    'cookie settings',
    'manage cookies',
    'privacy choices',
    'consent preferences'
  ];

  const APP_LINK_SCHEMES = [
    'intent://',
    'market://',
    'itms-apps://',
    'itms-appss://',
    'instagram://',
    'fb://',
    'fb-messenger://',
    'fb-story://',
    'fb-reels://',
    'threads://',
    'barcelona://',
    'metaai://',
    'meta-ai://',
    'whatsapp://'
  ];

  // Prevent app-store / deep-link hijacking on tap
  document.addEventListener('click', function(e) {
    const link = e.target && e.target.closest ? e.target.closest('a[href]') : null;
    if (!link) return;
    const url = (link.getAttribute('href') || '').toLowerCase();
    if (
      APP_LINK_SCHEMES.some(s => url.startsWith(s)) ||
      url.includes('play.google.com/store/apps') ||
      url.includes('apps.apple.com/app/') ||
      url.includes('itunes.apple.com/app/')
    ) {
      e.preventDefault();
      e.stopPropagation();
    }
  }, true);

  function isProtectedContainer(el) {
    if (!el || el.nodeType !== 1) return true;
    const tag = el.tagName ? el.tagName.toLowerCase() : '';
    if (tag === 'body' || tag === 'html' || tag === 'main' || tag === 'article' || tag === 'form') return true;
    if (el.id === 'root' || el.id === '__next' || el.id === 'app' || el.id === 'grok-app') return true;
    const testId = el.getAttribute
      ? ((el.getAttribute('data-test-id') || '') + ' ' + (el.getAttribute('data-testid') || '')).toLowerCase()
      : '';
    if (testId.includes('model-response') || testId.includes('user-query')) return true;
    if (el.querySelector('#prompt-textarea, #mobile-composer-prompt, textarea, input[type="email"], input[type="password"], [contenteditable="true"], [role="textbox"], main')) {
      return true;
    }
    try {
      const rect = el.getBoundingClientRect();
      const vw = window.innerWidth || 0;
      const vh = window.innerHeight || 0;
      if (vw > 0 && vh > 0 && rect.width > vw * 0.8 && rect.height > vh * 0.55) {
        return true;
      }
    } catch (_) {}
    return false;
  }

  function dismissModalCloseButtonIfPresent(el) {
    if (!el || !el.querySelectorAll) return;
    const role = el.getAttribute ? (el.getAttribute('role') || '').toLowerCase() : '';
    const isDialog = role === 'dialog' || role === 'alertdialog' || el.getAttribute('aria-modal') === 'true';
    if (!isDialog) return;
    const btns = el.querySelectorAll('button, a[role="button"]');
    for (let i = 0; i < btns.length; i++) {
      const b = btns[i];
      if (b.disabled || (b.dataset && b.dataset.colaiCloseClicked === '1')) continue;
      const aria = (b.getAttribute('aria-label') || '').trim().toLowerCase();
      const txt = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
      const hasCloseIcon = Boolean(b.querySelector && b.querySelector('use[href*="pplx-icon-x"]'));
      if (aria === 'close' || aria === 'dismiss' || hasCloseIcon || txt === 'close' || txt === 'not now' || txt === 'maybe later') {
        if (b.dataset) b.dataset.colaiCloseClicked = '1';
        try { b.click(); } catch (_) {}
        break;
      }
    }
  }

  function hideElement(el) {
    if (!el || el.dataset.colaiHidden === '1') return;
    dismissModalCloseButtonIfPresent(el);
    el.dataset.colaiHidden = '1';
    el.style.setProperty('display', 'none', 'important');
    el.style.setProperty('height', '0px', 'important');
    el.style.setProperty('visibility', 'hidden', 'important');
    el.style.setProperty('pointer-events', 'none', 'important');
  }

  let isUnlockingScroll = false;

  function unlockBodyScrollIfStuck() {
    if (isUnlockingScroll) return;
    isUnlockingScroll = true;
    try {
      if (document.documentElement) {
        if (document.documentElement.style.overflow === 'hidden') {
          document.documentElement.style.overflow = '';
        }
        if (document.documentElement.style.pointerEvents === 'none') {
          document.documentElement.style.pointerEvents = '';
        }
        if (document.documentElement.style.touchAction === 'none') {
          document.documentElement.style.touchAction = '';
        }
        if (document.documentElement.hasAttribute('data-scroll-locked')) {
          document.documentElement.removeAttribute('data-scroll-locked');
        }
      }
      if (document.body) {
        if (document.body.style.overflow === 'hidden') {
          document.body.style.overflow = '';
        }
        if (document.body.style.pointerEvents === 'none') {
          document.body.style.pointerEvents = '';
        }
        if (document.body.style.touchAction === 'none') {
          document.body.style.touchAction = '';
        }
        if (document.body.hasAttribute('data-scroll-locked')) {
          document.body.removeAttribute('data-scroll-locked');
        }
        try {
          if (window.getComputedStyle(document.body).pointerEvents === 'none') {
            document.body.style.setProperty('pointer-events', 'auto', 'important');
          }
          if (window.getComputedStyle(document.body).touchAction === 'none') {
            document.body.style.setProperty('touch-action', 'auto', 'important');
          }
        } catch (_) {}
      }

      // Restore #__next / #root / main and top-level wrappers if a hidden modal left aria-hidden or inert
      const hasOpenModal = Array.from(
        document.querySelectorAll('[role="dialog"][aria-modal="true"], [role="alertdialog"][aria-modal="true"]')
      ).some(d => d.dataset.colaiHidden !== '1' && window.getComputedStyle(d).display !== 'none' && window.getComputedStyle(d).visibility !== 'hidden');

      if (!hasOpenModal) {
        document.querySelectorAll('#__next, #root, #app, main, body > div[aria-hidden="true"], body > div[data-aria-hidden="true"], body > div[inert]').forEach(rootEl => {
          if (rootEl.getAttribute('aria-hidden') === 'true') rootEl.removeAttribute('aria-hidden');
          if (rootEl.getAttribute('data-aria-hidden') === 'true') rootEl.removeAttribute('data-aria-hidden');
          if (rootEl.hasAttribute('inert')) rootEl.removeAttribute('inert');
        });

        // Clear orphaned full-screen fixed empty backdrops (e.g. Radix/FloatingUI overlay behind a hidden CMP dialog)
        const vw = window.innerWidth || 0;
        const vh = window.innerHeight || 0;
        if (vw > 0 && vh > 0) {
          const fixedNodes = document.querySelectorAll('body > div, [data-radix-portal] > div, [data-floating-ui-portal] > div');
          for (let i = 0; i < fixedNodes.length; i++) {
            const node = fixedNodes[i];
            if (node.dataset.colaiHidden === '1') continue;
            if (node.querySelector('main, textarea, input, button, a, [contenteditable="true"], [role="textbox"], iframe, canvas, video, svg')) continue;
            const txt = (node.textContent || '').trim();
            if (txt.length > 0) continue;
            try {
              const cs = window.getComputedStyle(node);
              if (cs.position !== 'fixed' || cs.display === 'none' || cs.pointerEvents === 'none') continue;
              const rect = node.getBoundingClientRect();
              if (rect.width >= vw * 0.85 && rect.height >= vh * 0.85) {
                hideElement(node);
              }
            } catch (_) {}
          }
        }
      }
    } finally {
      isUnlockingScroll = false;
    }
  }

  function dismissCookiesInRoot(root) {
    if (!root || !root.querySelectorAll) return;

    // 1. Click known consent buttons (both top-level buttons & CMP containers)
    const buttons = root.querySelectorAll(
      'button, div[role="button"], a[role="button"], [data-testid="confirmationSheetConfirm"], [data-testid="cookie-policy-manage-dialog-accept-button"], #onetrust-accept-btn-handler, #CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll'
    );
    for (let i = 0; i < buttons.length; i++) {
      const btn = buttons[i];
      if (btn.dataset && btn.dataset.colaiCookieClicked === '1') continue;
      if (btn.closest && btn.closest('main, article')) continue;
      const txt = (btn.textContent || '').trim().toLowerCase();
      if (
        btn.id === 'onetrust-accept-btn-handler' ||
        btn.id === 'CybotCookiebotDialogBodyLevelButtonLevelOptinAllowAll' ||
        (txt.length > 0 && txt.length < 44 && ACCEPT_COOKIE_PHRASES.has(txt))
      ) {
        if (btn.dataset) btn.dataset.colaiCookieClicked = '1';
        try { btn.click(); } catch (_) {}
      }
    }

    // 2. Hide stubborn cookie consent dialogs/banners directly & clean up any portal backdrop
    const dialogs = root.querySelectorAll(
      '[role="dialog"], [role="alertdialog"], [aria-modal="true"], [id*="cookie" i], [class*="cookie" i], [id*="consent" i], [class*="consent" i]'
    );
    for (let i = 0; i < dialogs.length; i++) {
      const el = dialogs[i];
      if (el.dataset.colaiHidden === '1' || isProtectedContainer(el)) continue;
      const txt = (el.textContent || '').trim().toLowerCase();
      if (txt.length > 0 && txt.length < 1800 && COOKIE_TEXT_HINTS.some(h => txt.includes(h))) {
        hideElement(el);
        const portal = el.closest && el.closest('[data-radix-portal]');
        if (portal && !isProtectedContainer(portal)) {
          hideElement(portal);
        }
        unlockBodyScrollIfStuck();
      }
    }
    unlockBodyScrollIfStuck();
  }

  function dismissCookiesOnce() {
    dismissCookiesInRoot(document);
    // Inspect Shadow DOM hosts used by modern CMPs (Usercentrics, custom consent web components)
    const cmpHosts = document.querySelectorAll('#usercentrics-root, .usercentrics-root, [data-testid*="cookie" i]');
    for (let i = 0; i < cmpHosts.length; i++) {
      if (cmpHosts[i].shadowRoot) {
        dismissCookiesInRoot(cmpHosts[i].shadowRoot);
      }
    }
  }

  function hideProviderSpecificNags(root) {
    if (!root || !root.querySelectorAll) return;

    // ChatGPT: "Upgrade" header button across all pages
    if (host.includes('chatgpt.com') || host.includes('chat.openai.com')) {
      const btns = root.querySelectorAll('header button, button[class*="header-upgrade"]');
      for (let i = 0; i < btns.length; i++) {
        const b = btns[i];
        const t = (b.textContent || '').trim().toLowerCase();
        if (t === 'upgrade' || t === 'upgrade plan') hideElement(b);
      }
    }

    // Claude: "Free plan | Upgrade" header pill
    if (host.includes('claude.ai')) {
      const links = root.querySelectorAll('a[href*="/upgrade"]');
      for (let i = 0; i < links.length; i++) {
        const p = links[i].closest('p');
        if (p && !isProtectedContainer(p)) hideElement(p);
        else hideElement(links[i]);
      }
    }

    // Gemini: sign-in promo banner, iOS app upsell banner, Upgrade link & "Get App" button
    if (host.includes('gemini.google.com')) {
      const banners = root.querySelectorAll(
        'section.gem-banner-container, gem-banner, chat-app-banners, get-app-banner, ' +
        '[data-test-id="get-app-banner"], a[data-test-id="bard-g1-dynamic-upsell-menu-button"], ' +
        'a[href*="one.google.com/ai"][href*="utm_source=gemini"]'
      );
      for (let i = 0; i < banners.length; i++) {
        const banner = banners[i];
        const dismissBtn = banner.querySelector && banner.querySelector('button[data-test-id="dismiss-button"], button[aria-label="Close banner"]');
        if (dismissBtn && (!dismissBtn.dataset || dismissBtn.dataset.colaiCloseClicked !== '1')) {
          if (dismissBtn.dataset) dismissBtn.dataset.colaiCloseClicked = '1';
          try { dismissBtn.click(); } catch (_) {}
        }
        hideElement(banner);
      }
      const btns = root.querySelectorAll('gem-button, button');
      for (let i = 0; i < btns.length; i++) {
        const b = btns[i];
        const raw = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        const hasDownloadIcon = Boolean(b.querySelector && b.querySelector('mat-icon[fonticon="download"]'));
        const jslog = b.getAttribute ? (b.getAttribute('jslog') || '') : '';
        if (raw === 'get app' || (raw.includes('get app') && hasDownloadIcon) || jslog.startsWith('207886')) {
          hideElement(b.closest('gem-button') || b);
        }
      }
    }

    // Perplexity: "Open in App" pill buttons
    if (host.includes('perplexity.ai')) {
      const btns = root.querySelectorAll('button');
      for (let i = 0; i < btns.length; i++) {
        const b = btns[i];
        if ((b.textContent || '').trim().toLowerCase() === 'open in app') {
          const anim = b.closest('div.animate-in');
          hideElement(anim && !isProtectedContainer(anim) ? anim : b);
        }
      }
    }

    // Grok: "View in the Grok app" + "Open Grok" container
    if (host.includes('grok.com') || host.includes('x.ai')) {
      const dismissBtns = root.querySelectorAll('button[aria-label="Dismiss open-in-app banner"]');
      for (let i = 0; i < dismissBtns.length; i++) {
        const wrapper = dismissBtns[i].parentElement && dismissBtns[i].parentElement.parentElement;
        if (wrapper && !isProtectedContainer(wrapper)) hideElement(wrapper);
      }
    }

    // Meta AI: install banner & "Download app" button
    if (host.includes('meta.ai')) {
      const banners = root.querySelectorAll('[data-testid="app-install-banner"], [data-slot="app-install-banner"]');
      for (let i = 0; i < banners.length; i++) hideElement(banners[i]);
      const btns = root.querySelectorAll('button[data-slot="button"]');
      for (let i = 0; i < btns.length; i++) {
        const b = btns[i];
        if ((b.textContent || '').trim().toLowerCase() === 'download app') hideElement(b);
      }
    }
  }

  function sweepContainer(root) {
    if (!root || !root.querySelectorAll) return;
    hideProviderSpecificNags(root);
    const candidates = root.querySelectorAll(
      'div[role="banner"], div[role="dialog"], aside, section, [class*="banner" i], [class*="promo" i], [class*="upsell" i], [class*="app-modal" i], [data-testid*="banner" i]'
    );
    for (let i = 0; i < candidates.length; i++) {
      const el = candidates[i];
      if (el.dataset.colaiHidden === '1' || isProtectedContainer(el)) continue;
      const txt = (el.textContent || '').trim().toLowerCase();
      if (txt.length > 0 && txt.length < 280 && NAG_PHRASES.some(p => txt.includes(p))) {
        hideElement(el);
      }
    }
  }

  function checkSingleNode(node) {
    if (!node || node.nodeType !== 1 || node.dataset.colaiHidden === '1') return;
    // Skip mutations inside active chat messages/editors for zero typing/streaming overhead
    if (node.closest && node.closest('article, .markdown, .prose, #prompt-textarea, [contenteditable="true"]')) {
      return;
    }

    // Run provider-specific header/button checks on both the added node subtree and its parent
    hideProviderSpecificNags(node);
    if (node.parentElement) hideProviderSpecificNags(node.parentElement);

    if (node.closest && node.closest('main')) {
      return;
    }

    const idAttr = (node.id || '').toLowerCase();
    const role = node.getAttribute ? (node.getAttribute('role') || '') : '';
    const cls = typeof node.className === 'string' ? node.className.toLowerCase() : '';
    const isPopupOrBanner =
      role === 'dialog' ||
      role === 'alertdialog' ||
      role === 'banner' ||
      node.tagName === 'ASIDE' ||
      idAttr.includes('cookie') ||
      idAttr.includes('consent') ||
      cls.includes('cookie') ||
      cls.includes('consent') ||
      cls.includes('banner') ||
      cls.includes('promo') ||
      cls.includes('upsell') ||
      cls.includes('app-banner') ||
      cls.includes('app-upsell') ||
      cls.includes('download-app') ||
      cls.includes('open-in-app');

    if (isPopupOrBanner && !isProtectedContainer(node)) {
      const txt = (node.textContent || '').trim().toLowerCase();
      if (txt.length > 0 && txt.length < 1800 && COOKIE_TEXT_HINTS.some(h => txt.includes(h))) {
        dismissCookiesInRoot(node);
        hideElement(node);
        unlockBodyScrollIfStuck();
        setTimeout(unlockBodyScrollIfStuck, 80);
        setTimeout(unlockBodyScrollIfStuck, 350);
        return;
      }
      if (txt.length > 0 && txt.length < 280 && NAG_PHRASES.some(p => txt.includes(p))) {
        hideElement(node);
        return;
      }
    }
    if (isPopupOrBanner) {
      dismissCookiesInRoot(node);
    }
    sweepContainer(node);
  }

  function initialSweep() {
    dismissCookiesOnce();
    sweepContainer(document);
    unlockBodyScrollIfStuck();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', initialSweep, { once: true });
  } else {
    initialSweep();
  }

  // Lightweight post-hydration sweeps for SPAs mounting cookie/app prompts dynamically
  setTimeout(initialSweep, 450);
  setTimeout(initialSweep, 1400);
  setTimeout(initialSweep, 2800);
  setTimeout(dismissCookiesOnce, 3200);
  setTimeout(() => { hideProviderSpecificNags(document); }, 5000);
  setTimeout(() => { dismissCookiesOnce(); hideProviderSpecificNags(document); }, 8000);

  if (window.MutationObserver) {
    const observer = new MutationObserver(function(mutations) {
      for (let i = 0; i < mutations.length; i++) {
        const added = mutations[i].addedNodes;
        for (let j = 0; j < added.length; j++) {
          if (added[j].nodeType === 1) {
            checkSingleNode(added[j]);
          }
        }
      }
    });
    observer.observe(document.documentElement, {
      childList: true,
      subtree: true
    });

    // Clear scroll/pointer locks applied asynchronously right after a consent modal is hidden
    const bodyLockObserver = new MutationObserver(function() {
      unlockBodyScrollIfStuck();
    });
    const observeLockTarget = function(target) {
      if (!target) return;
      bodyLockObserver.observe(target, {
        attributes: true,
        attributeFilter: ['style', 'data-scroll-locked', 'inert']
      });
    };
    observeLockTarget(document.documentElement);
    if (document.body) {
      observeLockTarget(document.body);
    } else {
      document.addEventListener('DOMContentLoaded', () => observeLockTarget(document.body), { once: true });
    }
  }
})();
