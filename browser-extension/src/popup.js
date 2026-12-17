const api = globalThis.browser ?? globalThis.chrome;
const ORIGINS = ["https://*.strava.com/*", "http://127.0.0.1/*"];

const $ = (id) => document.getElementById(id);

function fmt(epochSeconds) {
  return new Date(epochSeconds * 1000).toLocaleString(undefined, { dateStyle: "medium", timeStyle: "short" });
}

function set(dot, text, cls, msg) {
  $(dot).className = `dot ${cls}`;
  $(text).textContent = msg;
}

const JOSM_MESSAGES = {
  ok: "Login delivered. Add the heatmap from JOSM's Imagery menu, Strava heatmap.",
  unreachable: "JOSM not found. Start JOSM and enable Preferences, Remote Control. The extension keeps retrying every minute.",
  "no-plugin": "JOSM is running but the strava-heatmap plugin is missing. Install it in Preferences, Plugins.",
  forbidden: "JOSM refused. In Preferences, Remote Control, allow 'Receive Strava heatmap cookies'.",
  error: "JOSM returned an error.",
  unknown: "Waiting.",
};

async function render() {
  const granted = await api.permissions.contains({ origins: ORIGINS });
  $("permission").hidden = granted;
  const { state = {} } = await api.storage.local.get("state");

  switch (state.cookies) {
    case "ok":
      set("strava-dot", "strava-text", "ok", state.expires ? `Logged in. Valid until ${fmt(state.expires)}` : "Logged in.");
      break;
    case "expired":
      set("strava-dot", "strava-text", "bad", "Login expired. Open the Strava heatmap to refresh it.");
      break;
    case "missing":
      set("strava-dot", "strava-text", "bad", "Not logged in. Open the Strava heatmap and log in.");
      break;
    default:
      set("strava-dot", "strava-text", "", granted ? "Checking." : "Needs access, see above.");
  }

  if (state.cookies !== "ok") {
    set("josm-dot", "josm-text", "", "Waiting for a Strava login.");
  } else {
    const msg = JOSM_MESSAGES[state.josm] ?? JOSM_MESSAGES.unknown;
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
