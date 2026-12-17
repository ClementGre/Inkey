// Sends the active tab's host name to the Inkey keyboard, which listens on 127.0.0.1 only.
const ENDPOINT = "http://127.0.0.1:47821";
let last = { host: null, at: 0 };

function hostOf(url) {
  try {
    const u = new URL(url);
    return u.protocol === "https:" || u.protocol === "http:" ? u.hostname : null;
  } catch {
    return null;
  }
}

async function call(path, token, body) {
  return fetch(ENDPOINT + path, {
    method: body ? "POST" : "GET",
    headers: { "Content-Type": "application/json", "X-Inkey-Token": token },
    body: body ? JSON.stringify(body) : undefined,
  });
}

async function report(tab) {
  if (!tab || tab.incognito) return;
  const host = hostOf(tab.url);
  if (!host) return;
  const now = Date.now();
  if (host === last.host && now - last.at < 5000) return;
  const { token } = await browser.storage.local.get("token");
  if (!token) return;
  last = { host, at: now };
  try {
    await call("/site", token, { host });
  } catch {
    // The keyboard isn't listening (not enabled, or not started yet): nothing to do.
  }
}

// A field got focus: the keyboard is about to open on this tab's page.
browser.runtime.onMessage.addListener((message, sender) => {
  if (message && message.type === "focus") return report(sender.tab);
  if (message && message.type === "ping") {
    return call("/ping", message.token).then(
      (r) => (r.status === 204 ? "ok" : r.status === 401 ? "wrong-code" : `http-${r.status}`),
      () => "unreachable",
    );
  }
});

browser.tabs.onActivated.addListener(({ tabId }) => browser.tabs.get(tabId).then(report, () => {}));
browser.tabs.onUpdated.addListener((tabId, change, tab) => {
  if (change.url && tab.active) report(tab);
});
