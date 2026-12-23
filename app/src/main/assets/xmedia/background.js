// Reads what X sends its own page and passes on to the app whatever mentions a video, so the app can keep
// the video addresses and save a post's video. Nothing is asked of X that the page did not ask itself, and
// everything reaches the page unchanged.
// Raise "version" in manifest.json with every change to this file: the engine keeps an installed copy of a
// built-in extension, and an app update reaches it only when that version changes.
(() => {
  // Anything past this size is let through unread; a timeline is a few hundred thousand characters.
  const MAX_BYTES = 8 * 1024 * 1024;
  // Pages and the data they fetch, on either of X's names. Pictures, scripts and the videos themselves
  // come from other hosts and are never read.
  const FROM_X = ["*://x.com/*", "*://*.x.com/*", "*://twitter.com/*", "*://*.twitter.com/*"];

  function read(details) {
    let filter;
    try {
      filter = browser.webRequest.filterResponseData(details.requestId);
    } catch (e) {
      return {};
    }
    const chunks = [];
    let size = 0;
    filter.ondata = (event) => {
      // The page gets every piece as it comes, whether or not it is kept for reading.
      filter.write(event.data);
      if (size <= MAX_BYTES) {
        size += event.data.byteLength;
        if (size <= MAX_BYTES) chunks.push(event.data);
        else chunks.length = 0;
      }
    };
    filter.onstop = () => {
      filter.close();
      if (size === 0 || size > MAX_BYTES) return;
      try {
        const decoder = new TextDecoder("utf-8");
        let body = "";
        for (const chunk of chunks) body += decoder.decode(chunk, { stream: true });
        body += decoder.decode();
        if (body.includes("video.twimg.com")) {
          // The page that asked, for answers that do not say which post they belong to.
          const page = details.type === "main_frame" ? details.url : details.documentUrl || details.originUrl || "";
          browser.runtime.sendNativeMessage("xmedia", { body, page, private: details.incognito === true }).catch(() => {});
        }
      } catch (e) {
        // Something that cannot be read is no reason to disturb the page.
      }
    };
    filter.onerror = () => {
      try { filter.disconnect(); } catch (e) { /* already gone */ }
    };
    return {};
  }

  browser.webRequest.onBeforeRequest.addListener(read, { urls: FROM_X, types: ["main_frame", "xmlhttprequest"] }, ["blocking"]);
  // The app holds the first page back until this arrives, so that page is read too.
  browser.runtime.sendNativeMessage("xmedia", { ready: true }).catch(() => {});
})();
