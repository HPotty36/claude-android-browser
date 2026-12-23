// Runs in every top-level page. The app sends {id, cmd, args} over a native port and gets {id, result} back.
// Raise "version" in manifest.json with every change to this file: the engine keeps an installed copy of a
// built-in extension, and an app update reaches it only when that version changes.
(() => {
  if (window.top !== window) return;

  const MAX_CHARS = 30000;
  const TRUNCATED = "[truncated]";
  const SELECTOR =
    "a[href],button,input:not([type=hidden]),textarea,select," +
    "[role=button],[role=link],[role=tab],[role=checkbox],[role=menuitem],[onclick]";

  let refs = new Map();
  let highlighted = null;
  let previousOutline = "";

  function visible(el) {
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return false;
    const style = getComputedStyle(el);
    return style.visibility !== "hidden" && style.display !== "none";
  }

  function kindOf(el) {
    const tag = el.tagName.toLowerCase();
    const type = (el.getAttribute("type") || "").toLowerCase();
    const role = el.getAttribute("role");
    if (tag === "input") {
      if (type === "password") return "password";
      if (type === "checkbox" || type === "radio") return "checkbox";
      if (["button", "submit", "reset", "image"].includes(type)) return "button";
      return "textbox";
    }
    if (tag === "textarea") return "textbox";
    if (tag === "select") return "select";
    if (["link", "tab", "checkbox", "menuitem", "button"].includes(role)) return role;
    if (tag === "a") return "link";
    return "button";
  }

  function clean(text) {
    return (text || "").replace(/\s+/g, " ").trim();
  }

  const SENSITIVE_AUTOCOMPLETE = new Set([
    "current-password", "new-password", "one-time-code",
    "cc-number", "cc-csc", "cc-exp", "cc-exp-month", "cc-exp-year",
  ]);
  const SENSITIVE_NAME = /(^|[-_])(pass(word|wd|code)?|pin|cvv|cvc|otp)($|[-_])/i;

  function isSensitiveInput(el) {
    if (!el || el.tagName.toLowerCase() !== "input") return false;
    const type = (el.getAttribute("type") || "").toLowerCase();
    if (type === "password") return true;
    const ac = (el.getAttribute("autocomplete") || "").toLowerCase().split(/\s+/);
    if (ac.some((token) => SENSITIVE_AUTOCOMPLETE.has(token))) return true;
    if (type === "text" || type === "") {
      const idAndName = `${el.getAttribute("name") || ""} ${el.getAttribute("id") || ""}`;
      if (SENSITIVE_NAME.test(idAndName)) return true;
    }
    return false;
  }

  function hasSensitiveFieldInRoot(root) {
    if (!root || !root.querySelectorAll) return false;
    for (const input of root.querySelectorAll("input")) {
      if ((input.getAttribute("type") || "").toLowerCase() === "password") return true;
      if (visible(input) && isSensitiveInput(input)) return true;
    }
    for (const el of root.querySelectorAll("*")) {
      if (el.shadowRoot && hasSensitiveFieldInRoot(el.shadowRoot)) return true;
      if (el.tagName && el.tagName.toLowerCase() === "iframe") {
        try {
          if (el.contentDocument && hasSensitiveFieldInRoot(el.contentDocument)) return true;
        } catch (e) {
          // Cross-origin iframes cannot be inspected from the top document.
        }
      }
    }
    return false;
  }

  function visibleTextOf(el) {
    const kind = kindOf(el);
    if (kind === "textbox" || kind === "password" || kind === "select") return "";
    if (kind === "button" && el.tagName.toLowerCase() === "input") return clean(el.value);
    return clean(el.innerText);
  }

  function labelCandidates(el) {
    const kind = kindOf(el);
    return [
      el.getAttribute("aria-label"),
      el.labels && el.labels[0] ? el.labels[0].innerText : "",
      el.getAttribute("placeholder"),
      kind === "textbox" || kind === "password" || kind === "select" ? "" : el.innerText,
      kind === "button" && el.tagName.toLowerCase() === "input" ? el.value : "",
      el.getAttribute("title"),
      el.getAttribute("alt"),
      el.querySelector && el.querySelector("img[alt]") ? el.querySelector("img[alt]").getAttribute("alt") : "",
      el.getAttribute("name"),
    ];
  }

  function labelOf(el) {
    for (const candidate of labelCandidates(el)) {
      const text = clean(candidate);
      if (text) return text.slice(0, 80).replace(/"/g, "'");
    }
    return "";
  }

  function riskTextOf(el) {
    const seen = new Set();
    const parts = [];
    for (const candidate of labelCandidates(el)) {
      const text = clean(candidate);
      if (!text) continue;
      const key = text.toLowerCase();
      if (seen.has(key)) continue;
      seen.add(key);
      parts.push(text);
    }
    return parts.join(" ").slice(0, 500);
  }

  function describe(ref, el) {
    const kind = kindOf(el);
    let line = `[${ref}] ${kind} "${labelOf(el)}"`;
    if (kind === "password" || isSensitiveInput(el)) line += ' value=""'; // never expose passwords or payment codes
    else if (kind === "textbox") line += ` value="${clean(el.value).slice(0, 100).replace(/"/g, "'")}"`;
    else if (kind === "checkbox") line += ` checked=${el.checked === true || el.getAttribute("aria-checked") === "true"}`;
    else if (kind === "select") {
      const selected = el.selectedOptions && el.selectedOptions[0]
        ? clean(el.selectedOptions[0].text).slice(0, 100).replace(/"/g, "'")
        : "";
      const opts = Array.from(el.options || [])
        .slice(0, 20)
        .map((o) => clean(o.text || o.value).slice(0, 40).replace(/"/g, "'"))
        .filter(Boolean);
      line += ` value="${selected}"`;
      if (opts.length) line += ` options=[${opts.map((o) => `"${o}"`).join(", ")}]`;
    }
    return line;
  }

  function snapshot() {
    refs = new Map();
    const lines = [];
    let hasPasswordField = false;
    let ref = 0;
    for (const el of document.querySelectorAll(SELECTOR)) {
      if (!visible(el)) continue;
      ref += 1;
      refs.set(ref, el);
      if (kindOf(el) === "password" || isSensitiveInput(el)) hasPasswordField = true;
      lines.push(describe(ref, el));
    }
    if (!hasPasswordField) hasPasswordField = hasSensitiveFieldInRoot(document);
    const body = document.body ? document.body.innerText : "";
    const bodyText = body.replace(/[ \t\u00a0]+/g, " ").replace(/\n\s*\n\s*\n+/g, "\n\n").trim();
    let text = lines.join("\n") + "\n--- page text ---\n" + bodyText;
    if (text.length > MAX_CHARS) text = text.slice(0, MAX_CHARS) + TRUNCATED;
    return { url: location.href, title: document.title, text, hasPasswordField };
  }

  function find(ref) {
    const el = refs.get(ref);
    return el && el.isConnected ? el : null;
  }

  function missing(ref) {
    return { error: `Element [${ref}] was not found. Read the page again.` };
  }

  function info(args) {
    const el = find(args.ref);
    if (!el) return missing(args.ref);
    return {
      label: labelOf(el),
      kind: kindOf(el),
      riskText: riskTextOf(el),
      visibleText: visibleTextOf(el).slice(0, 80).replace(/"/g, "'"),
    };
  }

  function hasPassword() {
    return { hasPasswordField: hasSensitiveFieldInRoot(document) };
  }

  function click(args) {
    const el = find(args.ref);
    if (!el) return missing(args.ref);
    el.scrollIntoView({ block: "center" });
    el.click();
    return { ok: `Clicked element [${args.ref}].` };
  }

  function type(args) {
    const el = find(args.ref);
    if (!el) return missing(args.ref);
    const kind = kindOf(el);
    if (kind === "password") return { error: "Passwords must be typed by the user themselves." };
    if (kind !== "textbox" && kind !== "select") return { error: `Element [${args.ref}] is not an input.` };
    el.scrollIntoView({ block: "center" });
    el.focus();
    if (kind === "select") {
      const wanted = clean(args.text);
      const wantedLower = wanted.toLowerCase();
      const match = Array.from(el.options || []).find(
        (o) => o.value === args.text || clean(o.text) === wanted || clean(o.text).toLowerCase() === wantedLower,
      );
      if (!match) return { error: `Option "${wanted}" was not found in select [${args.ref}].` };
      el.value = match.value;
    } else {
      el.value = args.text; // the content script sees the native setter, so page frameworks notice the events below
    }
    el.dispatchEvent(new InputEvent("input", { bubbles: true }));
    el.dispatchEvent(new Event("change", { bubbles: true }));
    if (args.submit) {
      const key = { key: "Enter", code: "Enter", keyCode: 13, which: 13, bubbles: true, cancelable: true };
      const proceed = el.dispatchEvent(new KeyboardEvent("keydown", key));
      el.dispatchEvent(new KeyboardEvent("keyup", key));
      if (proceed && el.form) {
        if (el.form.requestSubmit) el.form.requestSubmit();
        else el.form.submit();
      }
    }
    return { ok: `Typed into input [${args.ref}].` + (args.submit ? " Submitted." : "") };
  }

  function scroll(args) {
    const amount = Math.round(window.innerHeight * 0.8) * (args.direction === "up" ? -1 : 1);
    window.scrollBy(0, amount);
    const height = document.documentElement ? document.documentElement.scrollHeight : 0;
    return { ok: `Scrolled. Position ${Math.round(window.scrollY)} of page height ${height}.` };
  }

  function highlight(args) {
    if (highlighted && highlighted.isConnected) highlighted.style.outline = previousOutline;
    highlighted = null;
    const el = args.ref == null ? null : find(args.ref);
    if (el) {
      highlighted = el;
      previousOutline = el.style.outline;
      el.style.outline = "2px solid #ff7a00";
    }
    return { ok: "" };
  }

  // --- Translation: the page's visible text goes out in pieces and comes back translated. ---

  const MAX_TRANSLATE_CHARS = 60000;
  const UNTRANSLATED = new Set([
    "SCRIPT", "STYLE", "NOSCRIPT", "TEXTAREA", "INPUT", "SELECT", "OPTION",
    "CODE", "PRE", "KBD", "SAMP", "SVG", "MATH", "CANVAS", "IFRAME",
  ]);
  // How long the page may keep changing before its new text is looked at.
  const WATCH_PAUSE_MS = 700;
  let pieces = new Map(); // id -> { node, original }: text sent for translation that has not come back yet
  let shown = new Map(); // node -> { original, value }: text shown translated, with what it said before
  let memory = new Map(); // original text, trimmed -> its translation: text the page draws again is translated at once
  let blocks = new WeakMap(); // block element -> number, so runs of one paragraph can be sent together
  let nextBlock = 1;

  // A page's text nodes share their ancestors, so one collect asks about each element once: [seen] keeps the
  // answers for that collect only, since the page can change between two.
  function blockOf(el, seen) {
    const passed = [];
    let block = 0;
    for (let e = el; e; e = e.parentElement) {
      const known = seen.get(e);
      if (known !== undefined) {
        block = known;
        break;
      }
      passed.push(e);
      const display = getComputedStyle(e).display;
      if (display.startsWith("inline") || display === "contents") continue;
      if (!blocks.has(e)) blocks.set(e, nextBlock++);
      block = blocks.get(e);
      break;
    }
    for (const e of passed) seen.set(e, block);
    return block;
  }
  let nextPiece = 1;

  // Whether text inside [el] is left as it is: code, form fields, editable text, or marked not to translate.
  function excluded(el, seen) {
    if (!el) return false;
    let known = seen.get(el);
    if (known === undefined) {
      known = UNTRANSLATED.has(el.tagName.toUpperCase()) || el.isContentEditable ||
        el.getAttribute("translate") === "no" || el.classList.contains("notranslate") ||
        excluded(el.parentElement, seen);
      seen.set(el, known);
    }
    return known;
  }

  // 0 when [el] is hidden, 1 when it is far from the screen, 2 when it is near (a screen above, two below), 3 when
  // it is on screen. Only text near the screen is translated: the rest when the user scrolls towards it.
  const HIDDEN = 0, FAR = 1, NEAR = 2, ON_SCREEN = 3;
  function placeOf(el) {
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0 || rect.height <= 0) return HIDDEN;
    const height = window.innerHeight;
    // Far text is only given translations already known, so whether it is hidden does not matter yet.
    if (rect.bottom <= -height || rect.top >= height * 3) return FAR;
    const style = getComputedStyle(el);
    if (style.visibility === "hidden" || style.display === "none") return HIDDEN;
    return rect.bottom > 0 && rect.top < height ? ON_SCREEN : NEAR;
  }

  // Where a text node to translate is (see placeOf), or 0 when it is not one.
  function translatable(node, seen) {
    const text = node.nodeValue;
    const trimmed = text ? text.trim() : "";
    // Words, or East Asian punctuation on its own (a full stop after a link), which has its own form elsewhere.
    if (!trimmed || !(/\p{L}/u.test(trimmed) || /^[\u3000-\u303f\uff01-\uff60]+$/u.test(trimmed))) return 0;
    const parent = node.parentElement;
    if (!parent || excluded(parent, seen.excluded)) return 0;
    let place = seen.place.get(parent);
    if (place === undefined) {
      place = placeOf(parent);
      seen.place.set(parent, place);
    }
    return place;
  }

  // Whether [node] still shows the translation it was given; a page that changes the text makes it new text.
  function translated(node) {
    const was = shown.get(node);
    return was !== undefined && was.value === node.nodeValue;
  }

  function putBack(node, original, translation) {
    // The spaces around a piece hold the sentence together with its neighbours; keep them. A language written
    // without spaces has none to keep, so a space the translation asks for at either end is kept instead.
    const lead = original.match(/^\s*/)[0] || (/^\s/.test(translation) ? " " : "");
    const trail = original.match(/\s*$/)[0] || (/\s$/.test(translation) ? " " : "");
    const value = lead + translation.trim() + trail;
    node.nodeValue = value;
    shown.set(node, { original, value });
  }

  function forgetRemoved() {
    for (const node of shown.keys()) if (!node.isConnected) shown.delete(node);
  }

  // Goes through the page's text: what was translated before gets its translation from memory, the rest near the
  // screen is passed to [found] with where it is. Returns how many were left for [found].
  function walk(found) {
    if (!document.body) return 0;
    const seen = { excluded: new Map(), place: new Map(), block: new Map() };
    const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
    let left = 0;
    let node;
    while ((node = walker.nextNode())) {
      if (translated(node)) continue;
      const place = translatable(node, seen);
      if (!place) continue;
      const original = node.nodeValue;
      const known = memory.get(original.trim());
      if (known !== undefined) {
        putBack(node, original, known);
        continue;
      }
      if (place === FAR) continue;
      left++;
      if (found(node, place, seen) === false) break;
    }
    return left;
  }

  // Once a page is being translated, text it draws later is translated too: from memory when it was seen before
  // (a script drawing the same words again), else the app is told there is new text to collect.
  let watcher = null;
  let watchTimer = null;

  function look() {
    watchTimer = null;
    forgetRemoved();
    const left = walk(() => true);
    if (watcher) watcher.takeRecords();
    if (left > 0) send({ event: "untranslated" });
  }

  function lookSoon() {
    if (watchTimer === null) watchTimer = setTimeout(look, WATCH_PAUSE_MS);
  }

  function watch() {
    if (watcher || !document.body) return;
    watcher = new MutationObserver(lookSoon);
    watcher.observe(document.body, {
      childList: true, subtree: true, characterData: true,
      attributes: true, attributeFilter: ["class", "style", "hidden", "open"],
    });
    // Scrolling brings text near the screen that was left for later.
    window.addEventListener("scroll", lookSoon, { passive: true });
    window.addEventListener("resize", lookSoon, { passive: true });
  }

  function unwatch() {
    if (watcher) watcher.disconnect();
    watcher = null;
    window.removeEventListener("scroll", lookSoon);
    window.removeEventListener("resize", lookSoon);
    if (watchTimer !== null) clearTimeout(watchTimer);
    watchTimer = null;
  }

  // Resolves once the page has gone [QUIET_MS] without changing, or after [QUIET_MAX_MS] if it keeps changing: a
  // news page redraws its header and links right after it loads, and text read before that is thrown away.
  const QUIET_MS = 300;
  const QUIET_MAX_MS = 2500;
  function quiet() {
    return new Promise((resolve) => {
      if (!document.body) {
        resolve({ ok: "" });
        return;
      }
      let calm = null;
      let limit = null;
      const observer = new MutationObserver(() => {
        clearTimeout(calm);
        calm = setTimeout(done, QUIET_MS);
      });
      function done() {
        observer.disconnect();
        clearTimeout(calm);
        clearTimeout(limit);
        resolve({ ok: "" });
      }
      observer.observe(document.body, { childList: true, subtree: true, characterData: true });
      calm = setTimeout(done, QUIET_MS);
      limit = setTimeout(done, QUIET_MAX_MS);
    });
  }

  function language() {
    return {
      lang: (document.documentElement && document.documentElement.getAttribute("lang")) || "",
      sample: (document.body ? document.body.innerText : "").slice(0, 2000),
      hasPasswordField: hasSensitiveFieldInRoot(document),
    };
  }

  function collect(args) {
    const items = [];
    pieces = new Map();
    forgetRemoved();
    const limit = Math.min(args.maxChars || MAX_TRANSLATE_CHARS, MAX_TRANSLATE_CHARS);
    let chars = 0;
    walk((node, place, seen) => {
      const text = node.nodeValue;
      if (chars + text.length > limit) return false;
      chars += text.length;
      const id = nextPiece++;
      pieces.set(id, { node, original: text });
      items.push({ id, text, block: blockOf(node.parentElement, seen.block), onScreen: place === ON_SCREEN });
    });
    if (watcher) watcher.takeRecords();
    watch();
    return { items };
  }

  const MAX_MEMORY = 5000;
  function rememberTranslation(key, value) {
    if (memory.has(key)) memory.delete(key);
    memory.set(key, value);
    while (memory.size > MAX_MEMORY) {
      const oldest = memory.keys().next().value;
      memory.delete(oldest);
    }
  }

  function apply(args) {
    for (const item of args.items || []) {
      const piece = pieces.get(item.id);
      if (!piece || typeof item.text !== "string") continue;
      pieces.delete(item.id);
      rememberTranslation(piece.original.trim(), item.text);
      // Text the page drew again while this was out is in memory now; the next look puts it back.
      if (piece.node.isConnected && piece.node.nodeValue === piece.original) putBack(piece.node, piece.original, item.text);
    }
    if (watcher) watcher.takeRecords();
    return { ok: "" };
  }

  function restore() {
    unwatch();
    for (const [node, was] of shown) {
      if (node.isConnected && node.nodeValue === was.value) node.nodeValue = was.original;
    }
    pieces = new Map();
    shown = new Map();
    memory = new Map();
    return { ok: "" };
  }

  const commands = { snapshot, info, hasPassword, click, type, scroll, highlight, language, collect, apply, restore, quiet };

  let port = null;
  function send(payload) {
    if (!port) return;
    try {
      port.postMessage(payload);
    } catch (e) {
      port = null;
    }
  }

  function connect() {
    if (port) return;
    const next = browser.runtime.connectNative("browser");
    port = next;
    next.onDisconnect.addListener(() => {
      if (port === next) port = null;
    });
    next.onMessage.addListener(async (message) => {
      let result;
      try {
        const command = commands[message.cmd];
        result = command ? await command(message.args || {}) : { error: `Unknown command: ${message.cmd}` };
      } catch (e) {
        result = { error: `The page raised an error: ${e}` };
      }
      if (port === next) send({ id: message.id, result });
    });
  }

  connect();
  window.addEventListener("pageshow", (e) => {
    if (e.persisted) connect();
  });
})();
