const api = globalThis.browser ?? globalThis.chrome;
const ORIGINS = ["https://*.strava.com/*", "http://127.0.0.1/*"];

const $ = (id) => document.getElementById(id);
// Text in the browser's language (which follows the system language), from _locales/<lang>/messages.json
const t = (key, ...subs) => api.i18n.getMessage(key, subs);

document.documentElement.lang = api.i18n.getUILanguage();
for (const el of document.querySelectorAll("[data-i18n]")) el.textContent = t(el.dataset.i18n);

function fmt(epochSeconds) {
  return new Date(epochSeconds * 1000).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

function set(dot, text, cls, msg) {
  $(dot).className = `dot ${cls}`;
  $(text).textContent = msg;
}

const JOSM_MESSAGES = {
  ok: "josmOk",
  unreachable: "josmUnreachable",
  "no-plugin": "josmNoPlugin",
  forbidden: "josmForbidden",
  error: "josmError",
  unknown: "waiting",
};

async function render() {
  const granted = await api.permissions.contains({ origins: ORIGINS });
  $("permission").hidden = granted;
  const { state = {} } = await api.storage.local.get("state");

  switch (state.cookies) {
    case "ok":
      set("strava-dot", "strava-text", "ok", state.expires ? t("loggedInUntil", fmt(state.expires)) : t("loggedIn"));
      break;
    case "expired":
      set("strava-dot", "strava-text", "bad", t("loginExpired"));
      break;
    case "missing":
      set("strava-dot", "strava-text", "bad", t("notLoggedIn"));
      break;
    default:
      set("strava-dot", "strava-text", "", granted ? t("checking") : t("needsAccess"));
  }

  if (state.cookies !== "ok") {
    set("josm-dot", "josm-text", "", t("waitingLogin"));
  } else {
    const msg = t(JOSM_MESSAGES[state.josm] ?? JOSM_MESSAGES.unknown);
    const extra = state.josm === "error" && state.detail ? ` ${state.detail}` : "";
    set("josm-dot", "josm-text", state.josm === "ok" ? "ok" : "bad", msg + extra);
  }
}

$("grant").addEventListener("click", async () => {
  // must run directly in the click handler for the browser to show its prompt
  await api.permissions.request({ origins: ORIGINS });
  await api.runtime.sendMessage({ type: "send" });
  render();
});

$("open").addEventListener("click", () => {
  api.runtime.sendMessage({ type: "open-heatmap" });
  window.close();
});

$("send").addEventListener("click", async () => {
  $("send").disabled = true;
  await api.runtime.sendMessage({ type: "send" });
  $("send").disabled = false;
  render();
});

api.storage.onChanged.addListener(render);
render();
api.runtime.sendMessage({ type: "send" }).then(render);
