// ColAI Shield - Global DNT & Sec-GPC privacy header injector across all GeckoView containers
(function() {
  'use strict';

  if (typeof browser === 'undefined' || !browser.webRequest || !browser.webRequest.onBeforeSendHeaders) {
    return;
  }

  function appendPrivacyHeaders(details) {
    const headers = details.requestHeaders || [];
    let hasDnt = false;
    let hasGpc = false;

    for (let i = 0; i < headers.length; i++) {
      const name = (headers[i].name || '').toLowerCase();
      if (name === 'dnt') hasDnt = true;
      else if (name === 'sec-gpc') hasGpc = true;
    }

    if (!hasDnt) {
      headers.push({ name: 'DNT', value: '1' });
    }
    if (!hasGpc) {
      headers.push({ name: 'Sec-GPC', value: '1' });
    }

    return { requestHeaders: headers };
  }

  browser.webRequest.onBeforeSendHeaders.addListener(
    appendPrivacyHeaders,
    { urls: ['http://*/*', 'https://*/*'] },
    ['blocking', 'requestHeaders']
  );
})();
