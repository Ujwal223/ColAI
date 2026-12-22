// ColAI Arena Bridge - On-demand content script for multi-AI guest prompt dispatch and streaming extraction
(function() {
  'use strict';

  const NATIVE_APP_ID = 'colai_arena';
  const href = (window.location.href || '').toLowerCase();
  const host = (window.location.hostname || '').toLowerCase();

  // Never attach native messaging on auth/SSO/login routes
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
    host.includes('auth.anthropic') ||
    host.includes('account.proton.me')
  ) {
    return;
  }

  // Only top-level frames participate in Arena orchestration
  if (window.top !== window.self) {
    return;
  }

  let isArenaSessionActive = false;
  let authClickGuardAttached = false;
  let bootWatchersStarted = false;

  // Block user navigation to login/auth routes in AI Arena so personal accounts cannot be banned
  const AUTH_PATH_HINTS = ['/login', '/signin', '/signup', '/auth', '/oauth', '/sso'];
  const AUTH_HOST_HINTS = [
    'accounts.google.',
    'appleid.apple.',
    'login.live.',
    'login.microsoftonline.',
    'auth.openai.',
    'auth0.openai.',
    'auth.anthropic.',
    'account.proton.me',
    'auth.meta.'
  ];

  function attachAuthClickGuard() {
    if (authClickGuardAttached) return;
    authClickGuardAttached = true;
    document.addEventListener('click', function(e) {
      if (!isArenaSessionActive) return;
      const target = e.target && e.target.closest ? e.target.closest('a[href], button') : null;
      if (!target) return;
      if (target.tagName === 'A') {
        const linkHref = (target.getAttribute('href') || '').toLowerCase();
        if (
          AUTH_PATH_HINTS.some(p => linkHref.includes(p)) ||
          AUTH_HOST_HINTS.some(h => linkHref.includes(h))
        ) {
          e.preventDefault();
          e.stopPropagation();
        }
        return;
      }
      const label = ((target.getAttribute('aria-label') || '') + ' ' + (target.textContent || '')).trim().toLowerCase();
      if (label === 'sign in' || label === 'log in' || label === 'sign up' || label === 'log in or sign up') {
        e.preventDefault();
        e.stopPropagation();
      }
    }, true);
  }

  const ADAPTERS = [
    {
      id: 'chatgpt',
      match: h => h.includes('chatgpt.com') || h.includes('chat.openai.com'),
      inputs: [
        '#mobile-composer-prompt',
        'textarea[data-mobile-composer-prompt]',
        'textarea[name="prompt"]',
        '#prompt-textarea',
        'textarea[data-testid="prompt-textarea"]',
        'div[contenteditable="true"].ProseMirror'
      ],
      sendButtons: [
        'button[data-composer-submit][aria-label*="Send" i]',
        'button[data-composer-submit]:not([aria-label*="Stop" i])',
        'button[data-testid="send-button"]',
        'button[aria-label="Send message"]',
        'button[aria-label*="Send" i]'
      ],
      stopButtons: [
        'span[data-composer-stop-icon]:not([hidden])',
        'span[data-composer-loading-icon]:not([hidden])',
        'button[data-composer-submit][aria-label*="Stop" i]',
        'button[data-testid="stop-button"]',
        'button[aria-label*="Stop" i]'
      ],
      responses: [
        'div[data-assistant-markdown]',
        'div[data-assistant-markdown-root]',
        'li[data-message-role="assistant"]',
        '[data-message-author-role="assistant"]',
        'article[data-testid^="conversation-turn"] .markdown',
        'span.x1lliihq.xa7awgv'
      ],
      multiNodeResponseSelector: 'span.x1lliihq.xa7awgv',
      newChat: ['a[href="/"]', 'button[data-testid="create-new-chat-button"]'],
      loginHints: ['form input[type="password"]', 'div[role="dialog"] button[data-beacon-action]']
    },
    {
      id: 'gemini',
      match: h => h.includes('gemini.google.com'),
      inputs: [
        'rich-textarea div.ql-editor[contenteditable="true"]',
        'div.ql-editor[aria-label*="Gemini" i]',
        '.ql-editor[contenteditable="true"]',
        'div[role="textbox"]:not(.ql-clipboard)'
      ],
      sendButtons: [
        'div[data-test-id="send-button-container"] button[aria-label*="Send" i]',
        'gem-icon-button.send-button.submit button:not([aria-label*="Mic" i])',
        'button[aria-label="Send message"]',
        'button[mattooltip*="Send" i]'
      ],
      stopButtons: [
        'div[data-test-id="send-button-container"] button[aria-label*="Stop" i]',
        'button[aria-label="Stop response" i]',
        'button[aria-label="Stop generating" i]',
        'gem-icon-button.stop button',
        'button[aria-label*="Stop" i]'
      ],
      responses: [
        'div[id^="model-response-message-content"]',
        'model-response-content structured-content-container message-content div.markdown-main-panel',
        'model-response message-content .markdown',
        'message-content div.markdown',
        '.model-response-text',
        'model-response-content message-content',
        'section[data-test-id="model-response"] div[data-model-response-turn-id]',
        'div[data-model-response-turn-id]',
        'section[data-test-id="model-response"] div[data-highlight-to-ask-host]',
        'section[data-test-id="model-response"]'
      ],
      newChat: ['button[aria-label*="New chat" i]', 'a[href="/app"]'],
      loginHints: ['form input[type="email"]', 'form input[type="password"]']
    },
    {
      id: 'duckai',
      match: h => h.includes('duck.ai'),
      inputs: [
        'div[data-testid="duckai-chat-input"] textarea[name="user-prompt"]',
        'textarea[name="user-prompt"]',
        'textarea[aria-label="Ask anything privately"]',
        'textarea[aria-label="Reply to Duck.ai"]'
      ],
      sendButtons: [
        'div[data-testid="duckai-chat-input"] button[type="submit"][aria-label="Send"]:not([disabled])',
        'button[type="submit"][aria-label="Send"]:not([disabled])',
        'button[aria-label="Send"]'
      ],
      stopButtons: [
        'button[aria-label="Stop generating"]:not([disabled])'
      ],
      responses: [
        'div[data-citation-scope="true"] .FiWIqx2iP14IVKqO2gf8',
        'div[data-citation-scope="true"]',
        'div.NqEKrz_7_m5WAEP0iQs1'
      ],
      newChat: ['button[aria-label="Delete chat"]'],
      loginHints: ['form input[type="password"]']
    },
    {
      id: 'perplexity',
      match: h => h.includes('perplexity.ai'),
      inputs: [
        'div.composer-editable[data-lexical-editor="true"]',
        'div[data-lexical-editor="true"][role="textbox"]',
        'textarea[placeholder*="Ask" i]',
        '#ask-input',
        'div[contenteditable="true"]',
        'textarea'
      ],
      sendButtons: [
        'button[aria-label="Submit"]',
        'button[data-testid="submit-button"]',
        'button[aria-label*="Send" i]',
        'button[aria-label*="Submit" i]'
      ],
      stopButtons: ['button[aria-label*="Stop" i]', 'button[data-testid*="stop" i]'],
      responses: [
        'div[data-renderer="lm"].prose',
        '.prose.dark\\:prose-invert',
        '.prose',
        '[class*="answer"] .prose'
      ],
      newChat: [
        'button[aria-label*="Back to home" i]',
        'a[aria-label*="Back to home" i]',
        'button[aria-label*="New Thread" i]',
        'button[aria-label="Close"]:has(use[href*="pplx-icon-x"])',
        'button:has(use[href*="pplx-icon-x"])',
        'a[href="/"]'
      ],
      loginHints: ['form input[type="email"]', 'form input[type="password"]']
    },
    {
      id: 'meta',
      match: h => h.includes('meta.ai'),
      inputs: [
        'textarea[placeholder*="Ask" i]',
        'div[contenteditable="true"][role="textbox"]',
        'div[data-lexical-editor="true"][contenteditable="true"]',
        'div[role="textbox"]',
        'textarea',
        'div[contenteditable="true"]',
        'input[placeholder*="Ask" i]'
      ],
      sendButtons: [
        'button[aria-label*="Send" i]',
        'div[role="button"][aria-label*="Send" i]',
        'button[type="submit"]',
        'div[data-slot="button"] button[type="submit"]',
        'button[data-slot="button"]'
      ],
      stopButtons: ['button[aria-label*="Stop" i]'],
      responses: [
        'div.markdown-content div.ur-markdown',
        'div.prose.ur-markdown',
        'div.ur-markdown',
        'div.markdown-content',
        '[data-testid*="assistant" i]',
        '.markdown'
      ],
      newChat: ['a[href="/"]', 'button[aria-label*="New" i]'],
      loginHints: ['form input[type="password"]']
    },
    {
      id: 'lumo',
      match: h => h.includes('lumo.proton.me'),
      inputs: [
        'textarea.composer',
        '.composer-text-wrapper textarea',
        'textarea.tiptap.ProseMirror',
        'textarea',
        'div[contenteditable="true"].ProseMirror'
      ],
      sendButtons: [
        'button.composer-submit-button__action',
        '.composer-submit-button button',
        'button[type="submit"]',
        'button[aria-label*="Send" i]'
      ],
      stopButtons: [
        'button.composer-submit-button__action[aria-busy="true"]',
        'button.composer-submit-button__action:has(img[alt*="Stop" i])',
        'button[aria-label*="Stop" i]',
        '[aria-label*="Stop generating" i]'
      ],
      responses: [
        'div.lumo-chat-item[data-message-role="assistant"]',
        '.assistant-msg',
        '.progressive-markdown-content.markdown-rendering',
        '.progressive-markdown-content',
        '.markdown-rendering',
        '[class*="assistant" i] .markdown',
        '.markdown'
      ],
      newChat: ['button[aria-label*="New" i]', 'a[href*="/guest"]'],
      loginHints: ['form input[type="password"]']
    }
  ];

  const CAPTCHA_SELECTORS = [
    '#challenge-running',
    '#challenge-form',
    '#cf-turnstile',
    '[id*="turnstile"]',
    'iframe[src*="challenges.cloudflare.com"]',
    'iframe[src*="arkoselabs.com"]',
    'iframe[src*="hcaptcha.com"]',
    'iframe[src*="recaptcha"]'
  ];

  function hasCaptchaChallenge() {
    for (let i = 0; i < CAPTCHA_SELECTORS.length; i++) {
      try {
        const el = document.querySelector(CAPTCHA_SELECTORS[i]);
        if (el && isVisible(el, true)) return true;
      } catch (_) {}
    }
    return false;
  }

  const GENERIC_ADAPTER = {
    id: 'generic',
    inputs: ['#prompt-textarea', 'textarea[data-testid="prompt-textarea"]', 'div[contenteditable="true"].ProseMirror', '.ql-editor', 'div[role="textbox"]', 'textarea'],
    sendButtons: ['button[type="submit"]', 'button[aria-label*="Send" i]', 'button[aria-label*="Submit" i]'],
    stopButtons: ['button[aria-label*="Stop" i]'],
    responses: ['[data-message-author-role="assistant"]', '.prose', '.markdown', 'article'],
    newChat: [],
    loginHints: ['form input[type="password"]']
  };

  function getAdapter() {
    return ADAPTERS.find(a => a.match(host)) || GENERIC_ADAPTER;
  }

  function isHiddenByStyleOrAttr(el, checkAriaAndOpacity) {
    if (!el || !el.isConnected) return true;
    if (el.hasAttribute('hidden')) return true;
    if (el.closest && el.closest('[hidden]')) return true;
    const style = window.getComputedStyle(el);
    if (style.display === 'none' || style.visibility === 'hidden') return true;
    if (checkAriaAndOpacity) {
      if (style.opacity === '0') return true;
      if (el.getAttribute('aria-hidden') === 'true' || (el.closest && el.closest('[aria-hidden="true"]'))) {
        return true;
      }
      if (parseFloat(style.opacity || '1') < 0.05 || style.pointerEvents === 'none') {
        return true;
      }
    }
    return false;
  }

  function isIgnoredResponseNode(adapterId, el) {
    if (!el) return true;
    const txt = (el.textContent || '').replace(/\s+/g, ' ').trim();
    const hasImg = Boolean(el.querySelector && el.querySelector('img'));
    if (!hasImg && txt.length === 0) return true;
    if (adapterId === 'lumo') {
      const lower = txt.toLowerCase();
      if (
        lower === 'conversation encrypted' ||
        (lower.startsWith('conversation encrypted') && txt.length < 180) ||
        (lower.includes('end-to-end encrypted') && txt.length < 180) ||
        (lower.includes('zero-access encryption') && txt.length < 180)
      ) {
        return true;
      }
    }
    return false;
  }

  function isVisible(el, strictMode) {
    if (isHiddenByStyleOrAttr(el, Boolean(strictMode))) return false;
    if (strictMode && window.innerWidth > 0 && window.innerHeight > 0) {
      const rect = el.getBoundingClientRect();
      return rect.width > 0 && rect.height > 0;
    }
    return true;
  }

  function queryFirst(selectors, strictMode) {
    for (let i = 0; i < selectors.length; i++) {
      try {
        const el = document.querySelector(selectors[i]);
        if (!el) continue;
        if (strictMode && (el.disabled || el.getAttribute('aria-disabled') === 'true')) continue;
        if (isVisible(el, strictMode)) return el;
      } catch (_) {}
    }
    return null;
  }

  function queryMatchedNodes(selectors, adapterId) {
    for (let i = 0; i < selectors.length; i++) {
      try {
        const nodes = Array.from(document.querySelectorAll(selectors[i])).filter(
          el => isVisible(el, false) && !isIgnoredResponseNode(adapterId, el)
        );
        if (nodes.length > 0) {
          return { selector: selectors[i], nodes: nodes };
        }
      } catch (_) {}
    }
    return { selector: null, nodes: [] };
  }

  function isButtonDisabled(btn) {
    if (!btn) return true;
    return Boolean(
      btn.disabled ||
      btn.getAttribute('aria-disabled') === 'true' ||
      btn.hasAttribute('data-visually-disabled') ||
      btn.classList.contains('ds-button--disabled') ||
      btn.classList.contains('disabled')
    );
  }

  function findSendButton(adapter, inputEl) {
    const direct = queryFirst(adapter.sendButtons, false);
    if (direct) return direct;

    const scope = (inputEl && (inputEl.closest('form') || inputEl.parentElement?.parentElement?.parentElement)) || document;
    const candidates = Array.from(scope.querySelectorAll('button, div[role="button"]')).filter(el => isVisible(el, false));
    return candidates.find(btn => {
      const label = ((btn.getAttribute('aria-label') || '') + ' ' + (btn.textContent || '')).toLowerCase();
      if (label.includes('mic') || label.includes('voice') || label.includes('dictat') || label.includes('attach')) {
        return false;
      }
      return label.includes('send') || label.includes('submit') || label.includes('start generating') || btn.getAttribute('type') === 'submit';
    }) || null;
  }

  function setInputValue(inputEl, text) {
    inputEl.focus();
    const tag = inputEl.tagName.toLowerCase();

    if (tag === 'textarea' || tag === 'input') {
      const rawInput = inputEl.wrappedJSObject || inputEl;
      const prevVal = rawInput.value || '';

      let insertedViaExec = false;
      try {
        inputEl.select();
        insertedViaExec = document.execCommand('insertText', false, text) && inputEl.value === text;
      } catch (_) {}

      if (!insertedViaExec) {
        const proto = tag === 'textarea' ? window.HTMLTextAreaElement.prototype : window.HTMLInputElement.prototype;
        const descriptor = Object.getOwnPropertyDescriptor(proto, 'value');
        if (descriptor && descriptor.set) {
          descriptor.set.call(inputEl, text);
        } else {
          inputEl.value = text;
        }
      }

      // Reset React _valueTracker on unwrapped element so React detects value changes even offscreen
      try {
        const tracker = rawInput._valueTracker;
        if (tracker && typeof tracker.setValue === 'function') {
          tracker.setValue(prevVal);
        }
      } catch (_) {}

      try {
        const PageInputEvent = (window.wrappedJSObject && window.wrappedJSObject.InputEvent) || window.InputEvent;
        const PageEvent = (window.wrappedJSObject && window.wrappedJSObject.Event) || window.Event;
        rawInput.dispatchEvent(new PageInputEvent('input', { bubbles: true, composed: true, inputType: 'insertText', data: text }));
        rawInput.dispatchEvent(new PageEvent('change', { bubbles: true, composed: true }));
      } catch (_) {
        inputEl.dispatchEvent(new InputEvent('input', { bubbles: true, composed: true, inputType: 'insertText', data: text }));
        inputEl.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
      }

      // Fallback: invoke React onChange prop directly if React 18 ignored synthetic input
      try {
        const propsKey = Object.keys(rawInput).find(
          k => k.startsWith('__reactProps$') || k.startsWith('__reactEventHandlers$')
        );
        if (propsKey && rawInput[propsKey] && typeof rawInput[propsKey].onChange === 'function') {
          rawInput[propsKey].onChange({
            target: rawInput,
            currentTarget: rawInput,
            type: 'change',
            bubbles: true,
            cancelable: true,
            preventDefault: function() {},
            stopPropagation: function() {},
            persist: function() {}
          });
        }
      } catch (_) {}

      inputEl.dispatchEvent(new KeyboardEvent('keyup', { key: 'Unidentified', bubbles: true, composed: true }));
      return;
    }

    let inserted = false;
    try {
      const selection = window.getSelection();
      const range = document.createRange();
      range.selectNodeContents(inputEl);
      selection.removeAllRanges();
      selection.addRange(range);
      inserted = document.execCommand('insertText', false, text) && (inputEl.textContent || '').trim().length > 0;
    } catch (_) {}

    if (!inserted) {
      if (inputEl.dataset && inputEl.dataset.lexicalEditor === 'true') {
        try {
          const dt = new DataTransfer();
          dt.setData('text/plain', text);
          inputEl.dispatchEvent(new ClipboardEvent('paste', { clipboardData: dt, bubbles: true, cancelable: true }));
          inserted = (inputEl.textContent || '').trim().length > 0;
        } catch (_) {}
      }
    }

    if (!inserted || (inputEl.textContent || '').trim().length === 0) {
      if (inputEl.classList && inputEl.classList.contains('ql-editor')) {
        inputEl.classList.remove('ql-blank');
        const p = document.createElement('p');
        p.textContent = text;
        inputEl.replaceChildren(p);
        try {
          const sel = window.getSelection();
          const rng = document.createRange();
          rng.selectNodeContents(p);
          rng.collapse(false);
          sel.removeAllRanges();
          sel.addRange(rng);
        } catch (_) {}
      } else {
        inputEl.textContent = text;
      }
    }

    try {
      inputEl.dispatchEvent(new InputEvent('beforeinput', { bubbles: true, cancelable: true, composed: true, inputType: 'insertText', data: text }));
      inputEl.dispatchEvent(new InputEvent('input', { bubbles: true, composed: true, inputType: 'insertText', data: text }));
    } catch (_) {
      inputEl.dispatchEvent(new Event('input', { bubbles: true, composed: true }));
    }
    try {
      inputEl.dispatchEvent(new CompositionEvent('compositionend', { bubbles: true, composed: true, data: text }));
    } catch (_) {}
    inputEl.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
    inputEl.dispatchEvent(new KeyboardEvent('keydown', { key: ' ', bubbles: true, composed: true }));
    inputEl.dispatchEvent(new KeyboardEvent('keyup', { key: ' ', bubbles: true, composed: true }));
  }

  function clickButtonFull(btn) {
    if (!btn) return;
    try {
      btn.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, composed: true }));
      btn.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, composed: true }));
      btn.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, composed: true }));
      btn.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, composed: true }));
    } catch (_) {}
    btn.click();
  }

  function dispatchEnterKey(inputEl) {
    const enterInit = {
      key: 'Enter',
      code: 'Enter',
      keyCode: 13,
      which: 13,
      bubbles: true,
      cancelable: true,
      composed: true
    };
    inputEl.dispatchEvent(new KeyboardEvent('keydown', enterInit));
    inputEl.dispatchEvent(new KeyboardEvent('keypress', enterInit));
    inputEl.dispatchEvent(new KeyboardEvent('keyup', enterInit));
  }

  function triggerSend(adapter, inputEl, onDispatched) {
    let tries = 0;
    const maxTries = 18;

    function attemptClick() {
      tries++;
      const btn = findSendButton(adapter, inputEl);
      if (btn && !isButtonDisabled(btn)) {
        clickButtonFull(btn);
        // For Angular/Quill editors (e.g. Gemini), verify input cleared and nudge Send/Enter if needed
        const sentText = ((inputEl.value !== undefined ? inputEl.value : inputEl.textContent) || '').trim();
        if (adapter.id === 'gemini' && sentText.length > 0) {
          setTimeout(() => {
            const remaining = ((inputEl.value !== undefined ? inputEl.value : inputEl.textContent) || '').trim();
            const isBusy = Boolean(queryFirst(adapter.stopButtons, true));
            if (!isBusy && remaining === sentText) {
              const retryBtn = findSendButton(adapter, inputEl);
              if (retryBtn && !isButtonDisabled(retryBtn)) {
                clickButtonFull(retryBtn);
              } else {
                dispatchEnterKey(inputEl);
              }
            }
          }, 260);
        }
        onDispatched();
        return;
      }
      if (tries < maxTries) {
        setTimeout(attemptClick, 150);
        return;
      }

      const currentVal = (inputEl.value !== undefined ? inputEl.value : inputEl.textContent) || '';
      if (btn && currentVal.trim().length > 0) {
        if (btn.hasAttribute('data-visually-disabled')) {
          btn.removeAttribute('data-visually-disabled');
        }
        if (btn.disabled) btn.disabled = false;
        if (btn.getAttribute('aria-disabled') === 'true') btn.setAttribute('aria-disabled', 'false');
        clickButtonFull(btn);
        const form = inputEl.closest && inputEl.closest('form');
        if (form && currentVal.trim().length > 0) {
          setTimeout(() => {
            const afterVal = (inputEl.value !== undefined ? inputEl.value : inputEl.textContent) || '';
            if (afterVal.trim() === currentVal.trim()) {
              try {
                if (typeof form.requestSubmit === 'function') form.requestSubmit();
                else form.submit();
              } catch (_) {}
            }
          }, 180);
        }
      } else {
        dispatchEnterKey(inputEl);
      }
      onDispatched();
    }

    attemptClick();
  }

  // Dismiss inline login upsell cards or closable guest modals ("x" / "Stay logged out") before escalating
  function tryDismissLoginModals() {
    let acted = false;

    const inlineUpsells = document.querySelectorAll(
      'section[data-beacon-id="no_auth_login_upsell_banner"], section[data-conversation-inline-beacon]'
    );
    for (let i = 0; i < inlineUpsells.length; i++) {
      const card = inlineUpsells[i];
      if (card.style.display !== 'none') {
        card.style.setProperty('display', 'none', 'important');
        acted = true;
      }
    }

    const dialogs = document.querySelectorAll(
      '[role="dialog"], [role="alertdialog"], [aria-modal="true"], [data-testid*="login-modal" i], [data-testid*="auth-modal" i], [data-radix-portal] [data-state="open"], [data-floating-ui-portal] [data-state="open"]'
    );
    const DISMISS_LABELS = new Set([
      'x', '×', 'close', 'dismiss', 'stay logged out', 'continue without signing in',
      'continue as guest', 'try without an account', 'use without an account',
      'maybe later', 'no thanks', 'not now', 'skip', 'got it'
    ]);

    for (let i = 0; i < dialogs.length; i++) {
      const dlg = dialogs[i];
      if (!isVisible(dlg, false)) continue;
      // Leave Meta AI age dialog for its dedicated handler
      if (dlg.querySelector('select[aria-label="Year"]')) continue;

      const txt = (dlg.textContent || '').toLowerCase();
      const looksLikeDismissible =
        txt.includes('log in') ||
        txt.includes('sign in') ||
        txt.includes('sign up') ||
        txt.includes('create an account') ||
        txt.includes('continue with google') ||
        txt.includes('download our app') ||
        txt.includes('download the app') ||
        txt.includes('get the app') ||
        txt.includes('perplexity app') ||
        txt.includes('open in app') ||
        txt.includes('continue in app');
      if (!looksLikeDismissible) continue;

      const buttons = dlg.querySelectorAll('button, a[role="button"], a[href="#"]');
      for (let j = 0; j < buttons.length; j++) {
        const b = buttons[j];
        const aria = (b.getAttribute('aria-label') || '').trim().toLowerCase();
        const label = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        const hasCloseIcon = Boolean(b.querySelector && b.querySelector('use[href*="pplx-icon-x"]'));
        const isCloseBtn =
          aria === 'close' ||
          aria === 'dismiss' ||
          aria.includes('close') ||
          hasCloseIcon ||
          b.dataset.slot === 'dialog-close' ||
          (label.length > 0 && label.length < 36 && DISMISS_LABELS.has(label));
        if (isCloseBtn && !b.disabled) {
          clickButtonFull(b);
          acted = true;
          break;
        }
      }
    }
    if (tryResolveResponseChoice()) {
      acted = true;
    }
    return acted;
  }

  let lastChoiceClickAt = 0;

  // Automatically pick the first option when providers show A/B "choose a response" comparison gates
  function tryResolveResponseChoice() {
    const now = Date.now();
    if (now - lastChoiceClickAt < 1200) return false;

    const directCandidates = document.querySelectorAll(
      'button[data-testid*="paragen-prefer" i], ' +
      'button[data-testid*="prefer-response" i], ' +
      'button[data-testid*="choose-response" i], ' +
      'button[aria-label*="prefer this response" i], ' +
      'button[aria-label*="select this response" i]'
    );
    for (let i = 0; i < directCandidates.length; i++) {
      const btn = directCandidates[i];
      if (!btn.disabled && btn.dataset.colaiChoiceClicked !== '1' && isVisible(btn, true)) {
        btn.dataset.colaiChoiceClicked = '1';
        lastChoiceClickAt = now;
        clickButtonFull(btn);
        return true;
      }
    }

    const CHOICE_PHRASES = [
      'which response do you prefer',
      'choose a response',
      'prefer which response',
      'select a response',
      'compare responses'
    ];
    const BTN_LABELS = new Set([
      'prefer this response',
      'i prefer this response',
      'i prefer this',
      'use this response',
      'keep this response',
      'choose this response',
      'select this response',
      'prefer response 1',
      'prefer response a',
      'response 1',
      'response a'
    ]);

    const containers = document.querySelectorAll('[role="dialog"], [aria-modal="true"], main section, main form, main div');
    for (let i = 0; i < containers.length; i++) {
      const box = containers[i];
      if (!isVisible(box, false)) continue;
      const boxTxt = (box.textContent || '').toLowerCase();
      if (boxTxt.length > 4000) continue;
      if (!CHOICE_PHRASES.some(p => boxTxt.includes(p))) continue;

      const btns = box.querySelectorAll('button, [role="button"]');
      for (let j = 0; j < btns.length; j++) {
        const b = btns[j];
        if (b.disabled || b.dataset.colaiChoiceClicked === '1' || !isVisible(b, true)) continue;
        const label = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        const aria = (b.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim().toLowerCase();
        if (BTN_LABELS.has(label) || BTN_LABELS.has(aria)) {
          b.dataset.colaiChoiceClicked = '1';
          lastChoiceClickAt = now;
          clickButtonFull(b);
          return true;
        }
      }
    }
    return false;
  }

  function hasBlockingLoginModal() {
    const dialogs = document.querySelectorAll('[role="dialog"], [role="alertdialog"], [aria-modal="true"]');
    for (let i = 0; i < dialogs.length; i++) {
      const dlg = dialogs[i];
      if (!isVisible(dlg, true)) continue;
      if (dlg.querySelector('select[aria-label="Year"]')) continue;
      const rect = dlg.getBoundingClientRect ? dlg.getBoundingClientRect() : null;
      if (rect && (rect.width < 180 || rect.height < 120)) continue;
      const txt = (dlg.textContent || '').toLowerCase();
      if (
        txt.includes('log in') ||
        txt.includes('sign in') ||
        txt.includes('free limit') ||
        txt.includes('sign up to continue') ||
        txt.includes('create a free account')
      ) {
        return true;
      }
    }
    return false;
  }

  // Automate Meta AI "Welcome to Meta AI" age gate in 1.0-2.3s (age 25..64) without native ChoicePrompt
  let metaAgeInProgress = false;
  let metaAgeCompleted = false;

  function findMetaAgeDialog() {
    if (!host.includes('meta.ai')) return null;
    const dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"]');
    for (let i = 0; i < dialogs.length; i++) {
      const dlg = dialogs[i];
      if (isVisible(dlg, false) && dlg.querySelector('select[aria-label*="year" i], select[name*="year" i]')) {
        return dlg;
      }
    }
    return null;
  }

  function setNativeSelectValue(selectEl, optionEl) {
    if (!selectEl || !optionEl) return;
    const rawSelect = selectEl.wrappedJSObject || selectEl;
    const prevVal = rawSelect.value;
    const targetVal = optionEl.value;

    const valDesc = Object.getOwnPropertyDescriptor(window.HTMLSelectElement.prototype, 'value');
    if (valDesc && valDesc.set) {
      valDesc.set.call(selectEl, targetVal);
    } else {
      selectEl.value = targetVal;
    }

    const idxDesc = Object.getOwnPropertyDescriptor(window.HTMLSelectElement.prototype, 'selectedIndex');
    if (idxDesc && idxDesc.set) {
      idxDesc.set.call(selectEl, optionEl.index);
    }
    optionEl.selected = true;

    // Reset React's _valueTracker via unwrapped page object (Gecko WebExtension XrayWrapper hides expandos)
    try {
      const tracker = rawSelect._valueTracker;
      if (tracker && typeof tracker.setValue === 'function') {
        tracker.setValue(prevVal);
      }
    } catch (_) {}

    // Fire change only (never pre-fire input on <select>, which makes React dedupe change)
    try {
      const PageEvent = (window.wrappedJSObject && window.wrappedJSObject.Event) || window.Event;
      rawSelect.dispatchEvent(new PageEvent('change', { bubbles: true, composed: true }));
    } catch (_) {
      selectEl.dispatchEvent(new Event('change', { bubbles: true, composed: true }));
    }

    // Fallback: invoke React's __reactProps$ / __reactEventHandlers$ onChange directly
    try {
      const propsKey = Object.keys(rawSelect).find(
        k => k.startsWith('__reactProps$') || k.startsWith('__reactEventHandlers$')
      );
      if (propsKey && rawSelect[propsKey] && typeof rawSelect[propsKey].onChange === 'function') {
        rawSelect[propsKey].onChange({
          target: rawSelect,
          currentTarget: rawSelect,
          type: 'change',
          bubbles: true,
          cancelable: true,
          preventDefault: function() {},
          stopPropagation: function() {},
          persist: function() {}
        });
      }
    } catch (_) {}
  }

  function runMetaAgeGate(onDone) {
    if (metaAgeInProgress) return true;
    const dlg = findMetaAgeDialog();
    if (!dlg) return false;
    const yearSelect = dlg.querySelector('select[aria-label*="year" i], select[name*="year" i]');
    if (!yearSelect) return false;

    metaAgeInProgress = true;
    const age = 25 + Math.floor(Math.random() * 40); // 25..64 inclusive
    const targetYear = String(new Date().getFullYear() - age);
    const validOptions = Array.from(yearSelect.options).filter(o => o.value && !o.disabled);
    const chosenOption =
      validOptions.find(o => o.value === targetYear) ||
      validOptions[Math.min(Math.max(25, age), validOptions.length - 1)] ||
      validOptions[0];

    // Step 1 (~250ms): Focus Year selector WITHOUT .click() so GeckoView never opens native ChoicePrompt
    setTimeout(() => {
      try {
        yearSelect.scrollIntoView({ behavior: 'smooth', block: 'center' });
        yearSelect.focus({ preventScroll: true });
      } catch (_) {}
    }, 250);

    // Step 2 (550-950ms): Select random adult birth year (age 25..64) + any Month/Day selects
    const selectDelay = randomHumanDelayMs(550, 950);
    setTimeout(() => {
      if (chosenOption) {
        try {
          setNativeSelectValue(yearSelect, chosenOption);
        } catch (_) {}
      }
      const otherSelects = dlg.querySelectorAll('select:not([aria-label*="year" i]):not([name*="year" i])');
      for (let i = 0; i < otherSelects.length; i++) {
        const s = otherSelects[i];
        if (!s.value) {
          const opts = Array.from(s.options).filter(o => o.value && !o.disabled);
          if (opts.length > 0) {
            const pick = opts[Math.floor(Math.random() * Math.min(opts.length, 10))];
            try { setNativeSelectValue(s, pick); } catch (_) {}
          }
        }
      }
    }, selectDelay);

    // Step 3 (1250-2250ms total): Click Continue cleanly within 1.0-2.3s
    const continueDelay = Math.max(selectDelay + 450, randomHumanDelayMs(1250, 2250));
    setTimeout(() => {
      let waitTries = 0;
      const submitTimer = setInterval(() => {
        waitTries++;
        const buttons = dlg.querySelectorAll('button');
        let continueBtn = null;
        for (let i = 0; i < buttons.length; i++) {
          const b = buttons[i];
          if ((b.textContent || '').trim().toLowerCase() === 'continue') {
            continueBtn = b;
            break;
          }
        }
        if (continueBtn && !continueBtn.disabled) {
          clearInterval(submitTimer);
          clickButtonFull(continueBtn);
          setTimeout(() => {
            metaAgeInProgress = false;
            if (!findMetaAgeDialog()) {
              metaAgeCompleted = true;
            }
            if (typeof onDone === 'function') onDone();
          }, 350);
          return;
        }
        if (waitTries === 2 && chosenOption) {
          // Re-apply selection via React prop handler if first synthetic change did not unlock Continue
          setNativeSelectValue(yearSelect, chosenOption);
        }
        if (waitTries >= 8) {
          clearInterval(submitTimer);
          if (continueBtn) {
            if (continueBtn.disabled) continueBtn.disabled = false;
            clickButtonFull(continueBtn);
          }
          setTimeout(() => {
            metaAgeInProgress = false;
            if (!findMetaAgeDialog()) metaAgeCompleted = true;
            if (typeof onDone === 'function') onDone();
          }, 300);
        }
      }, 140);
    }, continueDelay);

    return true;
  }

  // Automate Duck.ai intro dismissal & Claude Haiku 5.5 selection with randomized 2.0-3.5s delays
  let duckAiSelectionInProgress = false;
  let duckAiHaikuConfirmed = false;

  function randomHumanDelayMs(minMs, maxMs) {
    return Math.floor(minMs + Math.random() * (maxMs - minMs));
  }

  function tryDismissDuckAiIntro() {
    if (!host.includes('duck.ai')) return false;
    let clicked = false;
    const hasComposer = Boolean(document.querySelector('textarea[name="user-prompt"]'));
    const roots = hasComposer
      ? document.querySelectorAll('[role="dialog"], [aria-modal="true"]')
      : document.querySelectorAll('[role="dialog"], [aria-modal="true"], main');
    const INTRO_BTNS = new Set(['get started', 'agree and continue', 'i agree', 'continue', 'next', 'accept']);
    for (let i = 0; i < roots.length; i++) {
      const dlg = roots[i];
      if (!isVisible(dlg, true)) continue;
      if (dlg.querySelector('textarea[name="user-prompt"]')) continue;
      const btns = dlg.querySelectorAll('button');
      for (let j = 0; j < btns.length; j++) {
        const b = btns[j];
        const lbl = (b.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        if (INTRO_BTNS.has(lbl) && !b.disabled && b.dataset.colaiIntroClicked !== '1') {
          b.dataset.colaiIntroClicked = '1';
          clickButtonFull(b);
          clicked = true;
          break;
        }
      }
    }
    return clicked;
  }

  function isDuckAiHaikuSelected() {
    if (!host.includes('duck.ai')) return true;
    if (duckAiHaikuConfirmed) return true;
    // Once first turn begins, Duck.ai hides the model-picker-button from the footer
    if (document.querySelector('div[data-citation-scope="true"], div.NqEKrz_7_m5WAEP0iQs1')) {
      duckAiHaikuConfirmed = true;
      return true;
    }
    const pickerBtn = document.querySelector('button[data-testid="model-picker-button"]');
    if (!pickerBtn) return false;
    const txt = (pickerBtn.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
    const matched = txt.includes('haiku 5.5') || txt.includes('claude haiku');
    if (matched) duckAiHaikuConfirmed = true;
    return matched;
  }

  function runDuckAiHaikuSelection(onDone) {
    if (!host.includes('duck.ai')) return false;
    if (isDuckAiHaikuSelected()) {
      duckAiHaikuConfirmed = true;
      return true;
    }
    if (duckAiSelectionInProgress) return true;

    const pickerBtn = document.querySelector('button[data-testid="model-picker-button"]');
    if (!pickerBtn || !isVisible(pickerBtn, true)) {
      tryDismissDuckAiIntro();
      return false;
    }

    duckAiSelectionInProgress = true;
    // Randomized sequence completes cleanly within 1.0-2.3s total
    const openDelay = randomHumanDelayMs(450, 950);
    setTimeout(() => {
      const liveBtn = document.querySelector('button[data-testid="model-picker-button"]');
      if (liveBtn && !isDuckAiHaikuSelected()) {
        try { liveBtn.focus(); } catch (_) {}
        clickButtonFull(liveBtn);
      }

      const pickDelay = randomHumanDelayMs(550, 1250);
      setTimeout(() => {
        let pickChecks = 0;
        const pickInterval = setInterval(() => {
          pickChecks++;
          let haikuBtn = document.querySelector('button[data-testid="model-picker-row-claude-haiku-5-5"]');
          if (!haikuBtn) {
            const menu = document.querySelector('div[role="menu"][aria-label="Choose a model"], [role="menu"]');
            if (menu) {
              const items = menu.querySelectorAll('button[role="menuitemradio"], button');
              for (let i = 0; i < items.length; i++) {
                const t = (items[i].textContent || '').toLowerCase();
                if (t.includes('haiku 5.5') || (t.includes('claude') && t.includes('haiku'))) {
                  haikuBtn = items[i];
                  break;
                }
              }
            }
          }
          if (haikuBtn) {
            clearInterval(pickInterval);
            try { haikuBtn.scrollIntoView({ block: 'nearest' }); } catch (_) {}
            clickButtonFull(haikuBtn);
            setTimeout(() => {
              duckAiSelectionInProgress = false;
              if (isDuckAiHaikuSelected()) {
                duckAiHaikuConfirmed = true;
              }
              if (typeof onDone === 'function') onDone();
            }, 300);
            return;
          }
          // Re-click picker once if menu failed to mount on first click
          if (pickChecks === 2) {
            const retryBtn = document.querySelector('button[data-testid="model-picker-button"]');
            if (retryBtn && retryBtn.getAttribute('aria-expanded') !== 'true') {
              clickButtonFull(retryBtn);
            }
          }
          if (pickChecks >= 10) {
            clearInterval(pickInterval);
            duckAiSelectionInProgress = false;
            if (typeof onDone === 'function') onDone();
          }
        }, 200);
      }, pickDelay);
    }, openDelay);

    return true;
  }

  function hasDuckAiLimitNotice() {
    if (!host.includes('duck.ai')) return false;
    const nodes = document.querySelectorAll('[role="alert"], [role="dialog"], [aria-modal="true"], main div, form');
    for (let i = 0; i < nodes.length; i++) {
      const el = nodes[i];
      if (!isVisible(el, false)) continue;
      const txt = (el.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
      if (txt.length === 0 || txt.length > 600) continue;
      if (
        txt.includes('daily limit') ||
        txt.includes('message limit') ||
        txt.includes('rate limit') ||
        txt.includes('limit reached') ||
        txt.includes('reached the limit') ||
        txt.includes('too many requests') ||
        txt.includes('try again tomorrow') ||
        txt.includes('quota exceeded')
      ) {
        return true;
      }
    }
    return false;
  }

  // Convert same-origin blob: images (e.g. Proton Lumo generated images) into compact data URLs for Compose
  const blobDataCache = new Map();
  const blobInFlight = new Set();

  function requestBlobDataUrl(blobUrl, liveImgEl, onResolved) {
    if (!blobUrl || blobDataCache.has(blobUrl) || blobInFlight.has(blobUrl)) return;
    blobInFlight.add(blobUrl);

    function finish(dataUrl) {
      blobInFlight.delete(blobUrl);
      if (dataUrl) {
        blobDataCache.set(blobUrl, dataUrl);
        if (typeof onResolved === 'function') onResolved();
      }
    }

    // Fast path: draw already-decoded <img> onto bounded canvas to keep IPC payloads small
    try {
      if (liveImgEl && liveImgEl.complete && liveImgEl.naturalWidth > 0) {
        const maxDim = 960;
        const scale = Math.min(1, maxDim / Math.max(liveImgEl.naturalWidth, liveImgEl.naturalHeight));
        const canvas = document.createElement('canvas');
        canvas.width = Math.max(1, Math.round(liveImgEl.naturalWidth * scale));
        canvas.height = Math.max(1, Math.round(liveImgEl.naturalHeight * scale));
        const ctx = canvas.getContext('2d');
        if (ctx) {
          ctx.drawImage(liveImgEl, 0, 0, canvas.width, canvas.height);
          const encoded = canvas.toDataURL('image/jpeg', 0.86);
          if (encoded && encoded.startsWith('data:image/')) {
            finish(encoded);
            return;
          }
        }
      }
    } catch (_) {}

    // Fallback: fetch blob and convert via FileReader
    try {
      fetch(blobUrl)
        .then(r => r.blob())
        .then(blob => {
          const reader = new FileReader();
          reader.onloadend = () => finish(typeof reader.result === 'string' ? reader.result : null);
          reader.onerror = () => finish(null);
          reader.readAsDataURL(blob);
        })
        .catch(() => finish(null));
    } catch (_) {
      finish(null);
    }
  }

  function stripLumoEncryptionChrome(text) {
    if (!text) return '';
    const linePattern = /^(?:[#*_`>\-\s]*)?(?:conversation(?:\s+is)?\s+encrypted|end-to-end\s+encrypted|zero-access\s+encryption)(?:[*_`.\s]*)$/i;
    const lines = text.replace(/\r\n/g, '\n').trim().split('\n');
    while (lines.length > 0 && (lines[0].trim() === '' || linePattern.test(lines[0].trim()))) {
      lines.shift();
    }
    while (lines.length > 0 && (lines[lines.length - 1].trim() === '' || linePattern.test(lines[lines.length - 1].trim()))) {
      lines.pop();
    }
    return lines
      .join('\n')
      .trim()
      .replace(/^(?:\*{0,2})conversation(?:\s+is)?\s+encrypted(?:\*{0,2})\s*/i, '')
      .replace(/\s*(?:\*{0,2})conversation(?:\s+is)?\s+encrypted(?:\*{0,2})$/i, '')
      .trim();
  }

  function extractFormattedText(root, onBlobResolved, adapterId) {
    if (!root) return '';
    // Keep a map of blob URLs to live DOM <img> elements so canvas conversion can read naturalWidth
    const liveBlobImgs = new Map();
    if (root.querySelectorAll) {
      root.querySelectorAll('img[src^="blob:"]').forEach(img => {
        const s = (img.getAttribute('src') || '').trim();
        if (s && !liveBlobImgs.has(s)) liveBlobImgs.set(s, img);
      });
    }

    const clone = root.cloneNode(true);
    clone.querySelectorAll(
      'button, svg, style, script, elicitations, base-feedback-form, .elicitations-container, ' +
      '.hide-from-message-actions, .licensed-image-source, .cdk-visually-hidden, .caption, .table-footer, ' +
      'h4[data-message-attribution], span[data-assistant-placeholder-slot], div[data-d-image-loading], ' +
      'div[data-d-pressable-sibling], div[data-assistant-message-actions], section[data-conversation-ads-supplement], ' +
      '.lumo-no-copy, .thinking-path, .action-toolbar, .inline-image-card__overlay, .lumo-avatar, ' +
      '[data-testid="chat-response-action-bar"], [data-testid="user-turn-actions"], ' +
      '[data-testid*="thinking" i], [aria-label*="thinking" i], ' +
      '.Mwz1HyTyhcvJUDkl_pgx, ' +
      'section[data-beacon-id*="login_upsell"], section[data-conversation-inline-beacon], [aria-hidden="true"]'
    ).forEach(n => n.remove());

    // Strip non-<button> thinking/chrome toggles (e.g. Meta AI "Show thinking" [role="button"] divs)
    clone.querySelectorAll('[role="button"]').forEach(n => {
      const lbl = (n.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
      if (
        n.hasAttribute('aria-expanded') ||
        lbl === 'show thinking' ||
        lbl === 'hide thinking' ||
        lbl === 'view thinking' ||
        lbl === 'thinking' ||
        lbl === 'show reasoning' ||
        lbl === 'hide reasoning' ||
        lbl.startsWith('thought for ') ||
        lbl.startsWith('thinking for ')
      ) {
        n.remove();
      }
    });

    if (adapterId === 'lumo') {
      clone.querySelectorAll('div, p, span, header, footer, section, aside').forEach(n => {
        if (!n.isConnected) return;
        const txt = (n.textContent || '').replace(/\s+/g, ' ').trim().toLowerCase();
        if (
          txt === 'conversation encrypted' ||
          txt === 'conversation is encrypted' ||
          txt === 'end-to-end encrypted' ||
          txt === 'zero-access encryption'
        ) {
          n.remove();
        }
      });
    }

    const parts = [];
    function extractTable(tableEl) {
      const rows = Array.from(tableEl.querySelectorAll('tr'));
      if (rows.length === 0) return;
      parts.push('\n');
      rows.forEach((tr, rowIdx) => {
        const cells = Array.from(tr.querySelectorAll('th, td')).map(cell =>
          (cell.textContent || '').replace(/\s+/g, ' ').replace(/\|/g, '/').trim()
        );
        if (cells.length === 0) return;
        parts.push('| ' + cells.join(' | ') + ' |\n');
        if (rowIdx === 0) {
          parts.push('| ' + cells.map(() => '---').join(' | ') + ' |\n');
        }
      });
      parts.push('\n');
    }

    function walk(node) {
      if (node.nodeType === Node.TEXT_NODE) {
        parts.push(node.nodeValue || '');
        return;
      }
      if (node.nodeType !== Node.ELEMENT_NODE) return;
      const tag = node.tagName.toLowerCase();

      if (tag === 'br') {
        parts.push('\n');
        return;
      }
      if (tag === 'img') {
        const src = (node.getAttribute('src') || '').trim();
        const alt = (node.getAttribute('alt') || 'Image').replace(/[\[\]]/g, '').trim();
        const w = parseInt(node.getAttribute('width') || '0', 10);
        if ((src.startsWith('http') || src.startsWith('data:image/')) && !(w > 0 && w <= 24)) {
          parts.push('\n![' + alt + '](' + src + ')\n\n');
        } else if (src.startsWith('blob:')) {
          const cached = blobDataCache.get(src);
          if (cached) {
            parts.push('\n![' + alt + '](' + cached + ')\n\n');
          } else {
            requestBlobDataUrl(src, liveBlobImgs.get(src) || null, onBlobResolved);
          }
        }
        return;
      }
      if (tag === 'table') {
        extractTable(node);
        return;
      }
      if (tag === 'pre') {
        const codeEl = node.querySelector('code');
        const langClass = codeEl ? Array.from(codeEl.classList).find(c => c.startsWith('language-')) : '';
        const lang = langClass ? langClass.replace('language-', '') : '';
        const codeText = (codeEl ? codeEl.textContent : node.textContent) || '';
        parts.push('\n```' + lang + '\n' + codeText.trimEnd() + '\n```\n\n');
        return;
      }
      if (tag === 'code') {
        parts.push('`' + (node.textContent || '') + '`');
        return;
      }
      if (tag === 'h1' || tag === 'h2' || tag === 'h3' || tag === 'h4') {
        const level = tag === 'h1' ? '# ' : tag === 'h2' ? '## ' : '### ';
        parts.push('\n' + level);
        node.childNodes.forEach(walk);
        parts.push('\n\n');
        return;
      }
      if (tag === 'li') {
        parts.push('\n- ');
        node.childNodes.forEach(walk);
        return;
      }
      if (tag === 'strong' || tag === 'b') {
        parts.push('**');
        node.childNodes.forEach(walk);
        parts.push('**');
        return;
      }

      if (tag === 'div' && node.getAttribute && node.getAttribute('data-d-component') === 'box') {
        parts.push('\n');
        node.childNodes.forEach(walk);
        parts.push('\n\n');
        return;
      }

      const isBlock = ['p', 'div', 'section', 'article', 'blockquote', 'ul', 'ol'].includes(tag);
      node.childNodes.forEach(walk);
      if (isBlock) parts.push('\n');
    }

    walk(clone);
    let formatted = parts
      .join('')
      .replace(/\n{3,}/g, '\n\n')
      .trim()
      .replace(/^(?:show|hide|view)\s+thinking\s*\n+/i, '')
      .trim();
    if (adapterId === 'lumo') {
      formatted = stripLumoEncryptionChrome(formatted);
    }
    return formatted;
  }

  let port = null;
  let activeObserver = null;
  let settleTimer = null;
  let emitTimer = null;
  let bootstrapCheck = null;
  let currentRequestId = null;

  function safePost(msg) {
    if (!port) return;
    try {
      port.postMessage(msg);
    } catch (_) {
      port = null;
    }
  }

  function stopObserving() {
    if (activeObserver) {
      activeObserver.disconnect();
      activeObserver = null;
    }
    if (settleTimer) {
      clearTimeout(settleTimer);
      settleTimer = null;
    }
    if (emitTimer) {
      clearTimeout(emitTimer);
      emitTimer = null;
    }
    if (bootstrapCheck) {
      clearInterval(bootstrapCheck);
      bootstrapCheck = null;
    }
  }

  const actionRegistry = new Map();

  const EXACT_CHROME_ACTION_LABELS = new Set([
    'copy', 'copy code', 'copy response', 'copy text', 'copy message', 'copy link',
    'share', 'like', 'like this response', 'dislike', 'dislike this response', 'good response', 'bad response',
    'thumbs up', 'thumbs down', 'helpful', 'not helpful', 'regenerate', 'redo', 'retry', 'try again',
    'edit', 'read aloud', 'listen', 'speak', 'mute', 'unmute', 'stop', 'stop generating',
    'show thinking', 'hide thinking', 'view thinking', 'thinking', 'thought process',
    'show thought process', 'hide thought process', 'show reasoning', 'hide reasoning',
    'send', 'submit', 'flag', 'report', 'feedback', 'more', 'more options', 'show more options', 'menu', 'options',
    'close', 'dismiss', 'hide', 'expand', 'collapse', 'sources', 'citations', 'links', 'search',
    'view all', 'show all', 'back', 'next', 'previous', 'scroll down', 'skip',
    'add files', 'add files, plugins, and more', 'add images', 'add images or pdfs', 'plugins',
    'computer', 'dictate', 'dictation', 'cancel dictation', '2nd opinion', 'second opinion',
    'tools', 'reasoning mode', 'delete chat', 'start voice chat', 'jump to latest response'
  ]);

  const BLOCKED_ACTION_TERMS = [
    'copy response', 'copy code', 'add files', 'add images', 'plugins', 'computer',
    'dictat', '2nd opinion', 'second opinion', 'claude haiku', 'haiku 5.5', 'sonnet',
    'gpt-', 'luna', 'mistral', 'gemma', 'upgrade', 'plus', 'pro plan', 'subscribe',
    'pricing', 'sign in', 'log in', 'sign up', 'create account', 'continue with',
    'get app', 'open app', 'open in app', 'download', 'install', 'export',
    'open in canvas', 'create image', 'generate image', 'upload', 'attach',
    'microphone', 'voice', 'tools', 'reasoning', 'show thinking', 'hide thinking', 'view thinking',
    'thought for ', 'thinking for ', 'delete chat', 'privacy', 'terms',
    'cookie', 'http://', 'https://', 'www.', '.com/', '.org/', '.io/'
  ];

  function containsComposerControl(container) {
    if (!container || !container.querySelector) return false;
    return Boolean(
      container.querySelector(
        'textarea, input:not([type="hidden"]), [contenteditable="true"], [role="textbox"], ' +
        '[data-lexical-editor], #ask-input, [data-testid="duckai-chat-input"]'
      )
    );
  }

  function extractActionButtonLabel(el) {
    if (!el) return '';
    const explicitLabel = el.querySelector && el.querySelector('.elicitation-label');
    if (explicitLabel) {
      return (explicitLabel.textContent || '').replace(/\s+/g, ' ').trim();
    }
    try {
      const clone = el.cloneNode(true);
      if (clone.querySelectorAll) {
        clone.querySelectorAll('svg, mat-icon, gem-icon, [aria-hidden="true"]').forEach(n => n.remove());
      }
      const cleaned = (clone.textContent || '').replace(/\s+/g, ' ').trim();
      if (cleaned) return cleaned;
    } catch (_) {}
    return (el.textContent || el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
  }

  function extractResponseActions(adapter, lastNode, requestId) {
    const results = [];
    // Meta AI DOM buttons frequently look like reply chips; disable interactive chips for Meta AI
    if (!lastNode || (adapter && adapter.id === 'meta')) return results;

    if (actionRegistry.size > 40) {
      actionRegistry.clear();
    }

    const turnRoot = (lastNode.closest && lastNode.closest(
      '[data-message-role="assistant"], [data-message-author-role="assistant"], ' +
      'article[data-testid^="conversation-turn"], section[data-test-id="model-response"], ' +
      'model-response-content, model-response, ' +
      'div.lumo-chat-item, div.NqEKrz_7_m5WAEP0iQs1'
    )) || lastNode;

    const turnRect = turnRoot.getBoundingClientRect ? turnRoot.getBoundingClientRect() : null;
    const seenLabels = new Set();
    let seq = 0;

    function considerElement(el, kind) {
      if (results.length >= 4 || !el || !el.isConnected) return;
      if (!isVisible(el, true) || isButtonDisabled(el)) return;
      if (el.hasAttribute && el.hasAttribute('aria-expanded')) return;

      // Skip Duck.ai picker/toolbar attributes and external links
      if (el.hasAttribute('data-tour-target')) return;
      const testId = (el.getAttribute('data-testid') || '').toLowerCase();
      if (
        testId.includes('model-picker') ||
        testId.includes('duckai-') ||
        testId.includes('copy') ||
        testId.includes('feedback')
      ) {
        return;
      }

      if (el.tagName && el.tagName.toLowerCase() === 'a') {
        const hrefVal = (el.getAttribute('href') || '').trim().toLowerCase();
        if (hrefVal && hrefVal !== '#' && !hrefVal.startsWith('javascript:')) return;
      }
      if (el.closest && el.closest(
        'a[href]:not([href="#"]):not([href^="javascript:"]), ' +
        'nav, header, footer, aside, [role="navigation"], [role="dialog"], [aria-modal="true"], [role="menu"], ' +
        'form, [data-composer-primary], [data-testid="duckai-chat-input"], [data-assistant-message-actions], ' +
        '[data-testid="chat-response-action-bar"], [data-testid="user-turn-actions"], [role="toolbar"], ' +
        '[class*="assistant-message-actions"], [data-testid*="thinking" i], [class*="thinking" i], ' +
        '.action-toolbar, .luminous-actions-container, .lumo-no-copy, ' +
        'base-feedback-form, section[data-beacon-id*="login_upsell"]'
      )) {
        return;
      }

      // Skip buttons sharing a close container with any chat composer input (e.g. Perplexity toolbar)
      let anc = el.parentElement;
      for (let depth = 0; depth < 3 && anc && anc !== turnRoot && anc !== document.body; depth++) {
        if (containsComposerControl(anc)) return;
        anc = anc.parentElement;
      }

      const rawLabel = extractActionButtonLabel(el);
      if (rawLabel.length < 2 || rawLabel.length > 85) return;

      const lower = rawLabel.toLowerCase();
      if (lower === 'copy' || lower.startsWith('copy ')) return;
      if (EXACT_CHROME_ACTION_LABELS.has(lower)) return;
      if (BLOCKED_ACTION_TERMS.some(term => lower.includes(term))) return;
      if (seenLabels.has(lower)) return;

      seenLabels.add(lower);
      const actionId = 'act_' + requestId + '_' + (seq++);
      actionRegistry.set(actionId, el);
      results.push({
        id: actionId,
        label: rawLabel,
        prompt: rawLabel,
        kind: kind
      });
    }

    // 1. Gemini follow-up prompt suggestion pills inside <elicitations>
    if (turnRoot.querySelectorAll) {
      turnRoot.querySelectorAll('elicitations button.elicitation-item, button.elicitation-item').forEach(btn => {
        considerElement(btn, 'followup');
      });
    }

    // 2. Interactive choice / option controls inside the assistant turn itself
    if (results.length < 4 && turnRoot.querySelectorAll) {
      turnRoot.querySelectorAll('button, [role="button"], [role="radio"]').forEach(btn => {
        considerElement(btn, 'option');
      });
    }

    // 3. Explicit suggestion / related question containers positioned at or below the turn
    if (results.length < 4) {
      document.querySelectorAll(
        '[data-testid*="related" i] button, [data-testid*="followup" i] button, ' +
        'button[data-test-id*="suggestion" i], .related-questions button, [class*="suggestion" i] button'
      ).forEach(btn => {
        if (results.length >= 4) return;
        if (turnRect && btn.getBoundingClientRect) {
          const r = btn.getBoundingClientRect();
          if (r.bottom < turnRect.top) return;
        }
        considerElement(btn, 'followup');
      });
    }

    return results;
  }

  function observeResponse(adapter, requestId, baselineCount, baselineLastNode, baselineImageUpsellCount, promptText) {
    stopObserving();
    currentRequestId = requestId;
    const promptTrimmed = (promptText || '').trim();
    let lastEmittedText = '';
    let lastResponseNode = null;
    let hasSeenNewContent = false;
    const startedAt = Date.now();
    let lastTextChangeAt = startedAt;

    function triggerBlobRefresh() {
      if (currentRequestId !== requestId) return;
      evaluate();
    }

    function extractCandidateText(matched) {
      const nodes = matched.nodes;
      if (nodes.length === 0) return '';

      if (adapter.multiNodeResponseSelector && matched.selector === adapter.multiNodeResponseSelector) {
        if (nodes.length <= baselineCount) return '';
        lastResponseNode = nodes[nodes.length - 1];
        const chunks = nodes
          .slice(baselineCount)
          .map(n => extractFormattedText(n, triggerBlobRefresh, adapter.id))
          .filter(t => t && t !== promptTrimmed);
        return chunks.join('\n\n').trim();
      }

      const lastNode = nodes[nodes.length - 1];
      // Strictly reject the exact pre-prompt DOM node so delayed updates to earlier turns never echo back
      if (baselineLastNode && nodes.length <= baselineCount && lastNode === baselineLastNode) {
        return '';
      }

      lastResponseNode = lastNode;
      const text = extractFormattedText(lastNode, triggerBlobRefresh, adapter.id);
      if (!text || text === promptTrimmed) return '';
      return text;
    }

    function finalizeResponse() {
      if (currentRequestId !== requestId) return;
      const actions = extractResponseActions(adapter, lastResponseNode, requestId);
      safePost({
        type: 'ARENA_RESPONSE',
        requestId: requestId,
        text: lastEmittedText,
        isStreaming: false,
        status: 'DONE',
        actions: actions,
        url: window.location.href
      });
      stopObserving();
    }

    function isResponseNodeBusy(node) {
      if (!node) return false;
      if (node.getAttribute && node.getAttribute('aria-busy') === 'true') return true;
      const turnSection = node.closest
        ? node.closest('section[data-test-id="model-response"][data-turn-status]')
        : null;
      const turnStatus = turnSection ? (turnSection.getAttribute('data-turn-status') || '').toLowerCase() : '';
      return Boolean(turnStatus && turnStatus !== 'settled');
    }

    function scheduleSettle() {
      if (settleTimer || blobInFlight.size > 0) return;
      settleTimer = setTimeout(() => {
        settleTimer = null;
        if (currentRequestId !== requestId || blobInFlight.size > 0) return;
        const stillBusy = Boolean(queryFirst(adapter.stopButtons, true)) || isResponseNodeBusy(lastResponseNode);
        if (!stillBusy || (Date.now() - lastTextChangeAt >= 5000)) {
          finalizeResponse();
        }
      }, 1050);
    }

    function evaluate() {
      if (currentRequestId !== requestId) return;

      tryDismissLoginModals();

      const matched = queryMatchedNodes(adapter.responses, adapter.id);
      const isStopVisible = Boolean(queryFirst(adapter.stopButtons, true));

      const latestText = extractCandidateText(matched);
      if (adapter.id === 'perplexity' && latestText) {
        const normalizedLatest = latestText.replace(/\s+/g, ' ').trim().toLowerCase();
        if (
          normalizedLatest.startsWith('sign up and repeat your request') ||
          normalizedLatest === 'sign up to continue'
        ) {
          safePost({
            type: 'ARENA_STATUS',
            requestId: requestId,
            status: 'NEEDS_LOGIN',
            reason: 'LOGIN',
            error: 'Perplexity requested sign-up — starting fresh session.',
            url: window.location.href
          });
          stopObserving();
          return;
        }
      }
      const isBusyNode = isResponseNodeBusy(lastResponseNode);
      if (latestText) {
        hasSeenNewContent = true;
      }

      if (hasSeenNewContent && latestText !== lastEmittedText) {
        lastEmittedText = latestText;
        lastTextChangeAt = Date.now();
        if (settleTimer) {
          clearTimeout(settleTimer);
          settleTimer = null;
        }
        safePost({
          type: 'ARENA_RESPONSE',
          requestId: requestId,
          text: latestText,
          isStreaming: true,
          status: 'STREAMING',
          url: window.location.href
        });
      }

      if (!hasSeenNewContent && hasCaptchaChallenge()) {
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: 'NEEDS_LOGIN',
          reason: 'CAPTCHA',
          error: 'Verification required.',
          url: window.location.href
        });
        stopObserving();
        return;
      }

      // Detect ChatGPT image-generation guest upsell where no image/text is generated without login
      if (adapter.id === 'chatgpt' && !hasSeenNewContent && !isStopVisible && (Date.now() - startedAt) > 2000) {
        const upsells = document.querySelectorAll(
          'section[data-beacon-id="no_auth_login_upsell_banner"][data-beacon-benefit-id="image_generation"], ' +
          'section[data-beacon-id="no_auth_login_upsell_banner"]'
        );
        if (upsells.length > baselineImageUpsellCount) {
          const upsellText = (upsells[upsells.length - 1].textContent || '').toLowerCase();
          if (upsellText.includes('create or edit images') || upsellText.includes('generate image')) {
            safePost({
              type: 'ARENA_RESPONSE',
              requestId: requestId,
              text: 'ChatGPT cannot generate images in Guest Mode without logging in.',
              isStreaming: false,
              status: 'DONE',
              url: window.location.href
            });
            stopObserving();
            return;
          }
        }
      }

      // Detect Duck.ai rate / daily limit and surface clean Claude limit status
      if (adapter.id === 'duckai' && !hasSeenNewContent && hasDuckAiLimitNotice()) {
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: 'NEEDS_LOGIN',
          reason: 'DUCK_LIMIT',
          error: 'Claude limit is hit for today.',
          url: window.location.href
        });
        stopObserving();
        return;
      }

      // If no response arrived after 2.5s and a non-dismissible login wall appeared (e.g. Perplexity 2-msg cap)
      if (!hasSeenNewContent && (Date.now() - startedAt) > 2500 && hasBlockingLoginModal()) {
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: 'NEEDS_LOGIN',
          reason: 'LOGIN',
          error: 'Guest limit reached — resetting guest session.',
          url: window.location.href
        });
        stopObserving();
        return;
      }

      const quietDuration = Date.now() - lastTextChangeAt;
      if (hasSeenNewContent && lastEmittedText.length > 0) {
        if (quietDuration >= 12000) {
          finalizeResponse();
          return;
        }
        if (!isStopVisible && !isBusyNode) {
          scheduleSettle();
        } else if (settleTimer) {
          clearTimeout(settleTimer);
          settleTimer = null;
        }
        return;
      }

      const maxWaitMs = (isStopVisible || isBusyNode) ? 180000 : 120000;
      if (!hasSeenNewContent && (Date.now() - startedAt) > maxWaitMs) {
        const hasInput = Boolean(queryFirst(adapter.inputs, false));
        const needsLogin = !hasInput || Boolean(queryFirst(adapter.loginHints, false)) || hasBlockingLoginModal();
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: needsLogin ? 'NEEDS_LOGIN' : 'ERROR',
          reason: needsLogin ? 'LOGIN' : 'ERROR',
          error: needsLogin ? 'Guest limit reached (login disabled).' : 'Timed out waiting for response.',
          url: window.location.href
        });
        stopObserving();
      }
    }

    activeObserver = new MutationObserver(() => {
      if (emitTimer) return;
      emitTimer = setTimeout(() => {
        emitTimer = null;
        evaluate();
      }, 200);
    });

    activeObserver.observe(document.documentElement, {
      childList: true,
      subtree: true,
      characterData: true,
      attributes: true,
      attributeFilter: ['aria-busy', 'data-turn-status', 'hidden', 'disabled', 'aria-disabled']
    });

    bootstrapCheck = setInterval(() => {
      if (currentRequestId !== requestId) {
        clearInterval(bootstrapCheck);
        bootstrapCheck = null;
        return;
      }
      evaluate();
    }, 600);
  }

  function handlePrompt(msg) {
    const adapter = getAdapter();
    const requestId = msg.requestId || String(Date.now());
    const prompt = msg.prompt || '';

    if (hasCaptchaChallenge()) {
      safePost({
        type: 'ARENA_STATUS',
        requestId: requestId,
        status: 'NEEDS_LOGIN',
        reason: 'CAPTCHA',
        error: 'CAPTCHA verification required.',
        url: window.location.href
      });
      return;
    }

    tryDismissLoginModals();
    tryDismissDuckAiIntro();
    if (findMetaAgeDialog()) {
      runMetaAgeGate();
    }
    if (adapter.id === 'duckai' && !isDuckAiHaikuSelected()) {
      runDuckAiHaikuSelection();
    }

    let attempts = 0;
    const maxAttempts = 150;
    const retry = setInterval(() => {
      // Do not consume input-wait budget while Meta AI age dialog or Duck.ai Haiku selection completes
      if (metaAgeInProgress || duckAiSelectionInProgress) return;
      attempts++;

      tryDismissLoginModals();
      tryDismissDuckAiIntro();
      if (!metaAgeCompleted && findMetaAgeDialog()) {
        runMetaAgeGate();
        return;
      }
      if (adapter.id === 'duckai' && !duckAiHaikuConfirmed && !isDuckAiHaikuSelected()) {
        runDuckAiHaikuSelection();
        return;
      }

      if (hasCaptchaChallenge()) {
        clearInterval(retry);
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: 'NEEDS_LOGIN',
          reason: 'CAPTCHA',
          error: 'CAPTCHA verification required.',
          url: window.location.href
        });
        return;
      }

      if (adapter.id === 'duckai' && hasDuckAiLimitNotice()) {
        clearInterval(retry);
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: 'NEEDS_LOGIN',
          reason: 'DUCK_LIMIT',
          error: 'Claude limit is hit for today.',
          url: window.location.href
        });
        return;
      }

      const inputEl = queryFirst(adapter.inputs, false);
      if (inputEl && !hasBlockingLoginModal()) {
        clearInterval(retry);
        const existingMatched = queryMatchedNodes(adapter.responses, adapter.id);
        const existingNodes = existingMatched.nodes;
        const baselineCount = existingNodes.length;
        const baselineLastNode = existingNodes.length > 0 ? existingNodes[existingNodes.length - 1] : null;
        const baselineImageUpsellCount = document.querySelectorAll('section[data-beacon-id="no_auth_login_upsell_banner"]').length;

        setInputValue(inputEl, prompt);
        safePost({ type: 'ARENA_STATUS', requestId: requestId, status: 'DISPATCHING', url: window.location.href });

        setTimeout(() => {
          triggerSend(adapter, inputEl, () => {
            observeResponse(adapter, requestId, baselineCount, baselineLastNode, baselineImageUpsellCount, prompt);
          });
        }, 160);
      } else if (attempts >= maxAttempts) {
        clearInterval(retry);
        const captcha = hasCaptchaChallenge();
        const duckLimit = adapter.id === 'duckai' && hasDuckAiLimitNotice();
        const hasLogin = Boolean(queryFirst(adapter.loginHints, false)) || hasBlockingLoginModal();
        safePost({
          type: 'ARENA_STATUS',
          requestId: requestId,
          status: (captcha || hasLogin || duckLimit) ? 'NEEDS_LOGIN' : 'ERROR',
          reason: captcha ? 'CAPTCHA' : (duckLimit ? 'DUCK_LIMIT' : (hasLogin ? 'LOGIN' : 'ERROR')),
          error: captcha
            ? 'CAPTCHA verification required.'
            : (duckLimit ? 'Claude limit is hit for today.' : (hasLogin ? 'Guest limit reached.' : 'Chat input not found on page.')),
          url: window.location.href
        });
      }
    }, 400);
  }

  function handleTriggerAction(msg) {
    const adapter = getAdapter();
    const requestId = msg.requestId || String(Date.now());
    const promptFallback = msg.prompt || '';
    const el = msg.actionId ? actionRegistry.get(msg.actionId) : null;

    if (el && el.isConnected && isVisible(el, true) && !isButtonDisabled(el)) {
      const existingMatched = queryMatchedNodes(adapter.responses, adapter.id);
      const existingNodes = existingMatched.nodes;
      const baselineCount = existingNodes.length;
      const baselineLastNode = existingNodes.length > 0 ? existingNodes[existingNodes.length - 1] : null;
      const baselineImageUpsellCount = document.querySelectorAll('section[data-beacon-id="no_auth_login_upsell_banner"]').length;

      clickButtonFull(el);
      safePost({ type: 'ARENA_STATUS', requestId: requestId, status: 'DISPATCHING', url: window.location.href });

      setTimeout(() => {
        // If clicking a suggestion populated the hidden input without auto-submitting, submit it
        const inputEl = queryFirst(adapter.inputs, false);
        const inputText = inputEl ? ((inputEl.value !== undefined ? inputEl.value : inputEl.textContent) || '').trim() : '';
        const isStreamingNow = Boolean(queryFirst(adapter.stopButtons, true));
        if (inputEl && inputText.length > 0 && !isStreamingNow) {
          triggerSend(adapter, inputEl, () => {
            observeResponse(adapter, requestId, baselineCount, baselineLastNode, baselineImageUpsellCount, promptFallback);
          });
        } else {
          observeResponse(adapter, requestId, baselineCount, baselineLastNode, baselineImageUpsellCount, promptFallback);
        }
      }, 220);
      return;
    }

    if (promptFallback) {
      handlePrompt({ requestId: requestId, prompt: promptFallback });
    } else {
      safePost({
        type: 'ARENA_STATUS',
        requestId: requestId,
        status: 'ERROR',
        reason: 'ERROR',
        error: 'Action is no longer available.',
        url: window.location.href
      });
    }
  }

  function handleStop() {
    const adapter = getAdapter();
    const stopBtn = queryFirst(adapter.stopButtons, false);
    if (stopBtn) {
      try { stopBtn.click(); } catch (_) {}
    }
    stopObserving();
  }

  function handleNewChat() {
    stopObserving();
    tryDismissLoginModals();
    const adapter = getAdapter();
    for (let i = 0; i < adapter.newChat.length; i++) {
      try {
        const candidates = document.querySelectorAll(adapter.newChat[i]);
        for (let j = 0; j < candidates.length; j++) {
          const btn = candidates[j];
          if (!isVisible(btn, false)) continue;
          if (btn.closest && btn.closest('[role="dialog"], [aria-modal="true"]')) continue;
          clickButtonFull(btn);
          return;
        }
      } catch (_) {}
    }
    window.location.href = window.location.origin;
  }

  function evaluateReadiness() {
    tryDismissLoginModals();
    tryDismissDuckAiIntro();
    const adapter = getAdapter();
    const captcha = hasCaptchaChallenge();
    const hasInput = Boolean(queryFirst(adapter.inputs, false));
    const hasAgeGate = Boolean(findMetaAgeDialog());
    if (hasAgeGate && !metaAgeCompleted) {
      runMetaAgeGate();
    }
    const needsDuckModel = adapter.id === 'duckai' && !isDuckAiHaikuSelected();
    if (needsDuckModel && !duckAiSelectionInProgress) {
      runDuckAiHaikuSelection();
    }
    const duckLimit = adapter.id === 'duckai' && hasDuckAiLimitNotice();
    const hasLogin = !hasAgeGate && (Boolean(queryFirst(adapter.loginHints, false)) || hasBlockingLoginModal());

    const readyNow = !captcha && !duckLimit && !hasLogin && hasInput && !hasAgeGate && !metaAgeInProgress && !needsDuckModel && !duckAiSelectionInProgress;
    return {
      status: captcha ? 'NEEDS_LOGIN' : (duckLimit ? 'NEEDS_LOGIN' : (readyNow ? 'READY' : (hasLogin ? 'NEEDS_LOGIN' : 'LOADING_PAGE'))),
      reason: captcha ? 'CAPTCHA' : (duckLimit ? 'DUCK_LIMIT' : (hasLogin ? 'LOGIN' : '')),
      error: captcha
        ? 'CAPTCHA verification required.'
        : (duckLimit ? 'Claude limit is hit for today.' : (hasLogin ? 'Guest limit reached.' : ''))
    };
  }

  function handlePing(msg) {
    const info = evaluateReadiness();
    safePost({
      type: 'ARENA_STATUS',
      requestId: msg.requestId || 'ping',
      status: info.status,
      reason: info.reason,
      error: info.error,
      url: window.location.href
    });
  }

  // Watch SPA hydration + Meta AI age gate + Duck.ai model switch until column emits READY
  let readinessMonitor = null;
  function startReadinessMonitor() {
    if (readinessMonitor) return;
    let ticks = 0;
    readinessMonitor = setInterval(() => {
      ticks++;
      if (!port) return;
      const info = evaluateReadiness();
      if (info.status === 'READY' || info.status === 'NEEDS_LOGIN' || ticks >= 120) {
        clearInterval(readinessMonitor);
        readinessMonitor = null;
        safePost({
          type: 'ARENA_STATUS',
          requestId: 'ping_boot',
          status: info.status === 'LOADING_PAGE' && ticks >= 120 ? 'READY' : info.status,
          reason: info.reason,
          error: info.error,
          url: window.location.href
        });
      }
    }, 650);
  }

  function startArenaBootWatchers() {
    if (bootWatchersStarted) return;
    bootWatchersStarted = true;
    // Proactively watch for Meta AI age dialog or Duck.ai Haiku 5.5 model setup on boot (Arena sessions only)
    if (host.includes('meta.ai')) {
      const checkMetaAgeOnBoot = () => {
        if (!isArenaSessionActive) return;
        if (!metaAgeCompleted && !metaAgeInProgress && findMetaAgeDialog()) {
          runMetaAgeGate();
        }
      };
      setTimeout(checkMetaAgeOnBoot, 250);
      setTimeout(checkMetaAgeOnBoot, 900);
      try {
        const bootObs = new MutationObserver(() => {
          if (!isArenaSessionActive || metaAgeCompleted) {
            bootObs.disconnect();
            return;
          }
          checkMetaAgeOnBoot();
        });
        bootObs.observe(document.documentElement, { childList: true, subtree: true });
        setTimeout(() => bootObs.disconnect(), 35000);
      } catch (_) {}
    } else if (host.includes('duck.ai')) {
      const checkDuckBoot = () => {
        if (!isArenaSessionActive) return;
        tryDismissDuckAiIntro();
        if (!duckAiHaikuConfirmed && !duckAiSelectionInProgress && !isDuckAiHaikuSelected()) {
          runDuckAiHaikuSelection();
        }
      };
      setTimeout(checkDuckBoot, 300);
      setTimeout(checkDuckBoot, 950);
      try {
        const duckObs = new MutationObserver(() => {
          if (!isArenaSessionActive || duckAiHaikuConfirmed) {
            duckObs.disconnect();
            return;
          }
          checkDuckBoot();
        });
        duckObs.observe(document.documentElement, { childList: true, subtree: true });
        setTimeout(() => duckObs.disconnect(), 35000);
      } catch (_) {}
    }
  }

  function activateArenaBridge() {
    if (isArenaSessionActive) return;
    isArenaSessionActive = true;
    attachAuthClickGuard();
    startArenaBootWatchers();
    startReadinessMonitor();
  }

  let reconnectAttempts = 0;

  function scheduleReconnect() {
    if (!isArenaSessionActive || port || reconnectAttempts >= 4) return;
    const delays = [400, 1000, 2000, 3500];
    const delayMs = delays[reconnectAttempts] || 2000;
    reconnectAttempts++;
    setTimeout(() => {
      if (!port) connect();
    }, delayMs);
  }

  function connect() {
    try {
      port = browser.runtime.connectNative(NATIVE_APP_ID);
      port.onMessage.addListener(msg => {
        reconnectAttempts = 0;
        if (!msg || !msg.type) return;
        // Only activate automations once Kotlin ArenaSessionBridge authorizes this session
        activateArenaBridge();
        if (msg.type === 'ARENA_INIT') {
          return;
        } else if (msg.type === 'ARENA_PROMPT') {
          handlePrompt(msg);
        } else if (msg.type === 'ARENA_TRIGGER_ACTION') {
          handleTriggerAction(msg);
        } else if (msg.type === 'ARENA_STOP') {
          handleStop();
        } else if (msg.type === 'ARENA_NEW_CHAT') {
          handleNewChat();
        } else if (msg.type === 'ARENA_PING') {
          handlePing(msg);
        }
      });
      port.onDisconnect.addListener(() => {
        port = null;
        stopObserving();
        if (isArenaSessionActive) {
          scheduleReconnect();
        }
      });
    } catch (_) {
      port = null;
    }
  }

  window.addEventListener('pageshow', () => { if (!port) connect(); });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible' && !port) connect();
  });

  connect();
})();
