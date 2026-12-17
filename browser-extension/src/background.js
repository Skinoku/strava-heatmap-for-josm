// Strava Heatmap for JOSM: sends the Strava heatmap cookies to JOSM
// (through its Remote Control on 127.0.0.1:8111) whenever they change.

const api = globalThis.browser ?? globalThis.chrome;

const JOSM = "http://127.0.0.1:8111";
const TILE_URL = "https://content-a.strava.com/identified/globalheat/all/hot/12/2046/1362.png";
const HEATMAP_PAGE = "https://www.strava.com/maps/global-heatmap";
// Only these cookies leave the browser. The Strava account session cookie is never sent.
const COOKIE_NAMES = ["CloudFront-Key-Pair-Id", "CloudFront-Policy", "CloudFront-Signature", "_strava_idcf"];
const REQUIRED = COOKIE_NAMES.slice(0, 3);
const RETRY_ALARM = "retry";

/** Reads the heatmap cookies; prefers those that would actually be sent to the tile server. */
async function readCookies() {
  const forTiles = await api.cookies.getAll({ url: TILE_URL });
  const anyStrava = await api.cookies.getAll({ domain: "strava.com" });
  const found = new Map();
  for (const c of [...forTiles, ...anyStrava]) {
    if (COOKIE_NAMES.includes(c.name) && !found.has(c.name) && c.value) found.set(c.name, c);
  }
  const header = COOKIE_NAMES.filter((n) => found.has(n)).map((n) => `${n}=${found.get(n).value}`).join("; ");
  const missing = REQUIRED.filter((n) => !found.has(n));
  return { header, missing, expires: policyExpiry(found.get("CloudFront-Policy")?.value) };
}

/** Expiry (epoch seconds) from the signed CloudFront policy, or null. */
function policyExpiry(policy) {
  if (!policy) return null;
  try {
    const json = atob(policy.replace(/-/g, "+").replace(/_/g, "=").replace(/~/g, "/"));
    const m = json.match(/"DateLessThan"\s*:\s*\{\s*"AWS:EpochTime"\s*:\s*(\d+)/);
    return m ? Number(m[1]) : null;
  } catch {
    return null;
  }
}

async function setState(patch) {
  const { state = {} } = await api.storage.local.get("state");
  const next = { ...state, ...patch, updated: Date.now() };
  await api.storage.local.set({ state: next });
  updateBadge(next);
  return next;
}

function updateBadge(state) {
  const text = state.josm === "ok" ? "" : state.cookies === "missing" ? "?" : "!";
  api.action.setBadgeText({ text });
  api.action.setBadgeBackgroundColor({ color: state.cookies === "missing" ? "#888" : "#d33" });
}

/**
 * Sends the cookies to JOSM.
 * @param {boolean} force send even if JOSM already has these cookies
 */
async function sendToJosm(force = false) {
  if (!(await hasHostAccess())) {
    return setState({ cookies: "no-permission", josm: "unknown" });
  }
  const { header, missing, expires } = await readCookies();
  if (missing.length) {
    return setState({ cookies: "missing", missing, expires: null });
  }
  if (expires && expires * 1000 < Date.now()) {
    return setState({ cookies: "expired", expires });
  }
  const { state = {} } = await api.storage.local.get("state");
  if (!force && state.josm === "ok" && state.sentHeader === (await digest(header))) {
    return state;
  }
  let josm;
  let detail = "";
  try {
    const res = await fetch(`${JOSM}/strava_cookies?cookie_key=${encodeURIComponent(header)}`, {
      cache: "no-store",
      credentials: "omit",
    });
    detail = (await res.text()).slice(0, 300);
    if (res.ok) josm = "ok";
    else if (res.status === 403) josm = "forbidden";
    else if (res.status === 400 || res.status === 404 || res.status === 501) josm = "no-plugin";
    else josm = "error";
  } catch {
    josm = "unreachable"; // JOSM not running, or Remote Control disabled
  }
  if (josm === "ok") {
    await api.alarms.clear(RETRY_ALARM);
  } else {
    // keep trying quietly, so the login arrives as soon as JOSM is started
    api.alarms.create(RETRY_ALARM, { periodInMinutes: 1 });
  }
  return setState({
    cookies: "ok",
    expires,
    josm,
    detail: josm === "ok" ? "" : detail,
    sentHeader: josm === "ok" ? await digest(header) : null,
    sentAt: josm === "ok" ? Date.now() : state.sentAt,
  });
}

/** Only a hash of the cookies is stored, to know whether JOSM already has them. */
async function digest(text) {
  const buf = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(text));
  return Array.from(new Uint8Array(buf), (b) => b.toString(16).padStart(2, "0")).join("");
}

async function hasHostAccess() {
  return api.permissions.contains({ origins: ["https://*.strava.com/*", "http://127.0.0.1/*"] });
}

let debounce;
api.cookies.onChanged.addListener(({ cookie, removed }) => {
  if (removed || !COOKIE_NAMES.includes(cookie.name) || !cookie.domain.endsWith("strava.com")) return;
  clearTimeout(debounce);
  // Strava sets the cookies one by one: wait for the whole set
  debounce = setTimeout(() => sendToJosm(), 1500);
});

api.alarms.onAlarm.addListener((alarm) => {
  if (alarm.name === RETRY_ALARM) sendToJosm();
});

api.runtime.onStartup.addListener(() => sendToJosm());
api.runtime.onInstalled.addListener(() => sendToJosm());
api.permissions.onAdded?.addListener(() => sendToJosm(true));

api.runtime.onMessage.addListener((msg, _sender, sendResponse) => {
  if (msg?.type === "send") {
    sendToJosm(true).then(sendResponse);
    return true;
  }
  if (msg?.type === "open-heatmap") {
    api.tabs.create({ url: HEATMAP_PAGE });
  }
  return false;
});
