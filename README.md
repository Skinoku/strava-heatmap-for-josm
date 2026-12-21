# Strava Heatmap for JOSM

Use the high-resolution [Strava global heatmap](https://www.strava.com/maps/global-heatmap) in JOSM
without copying cookies by hand.

Two pieces work together:

| Piece | What it does |
|---|---|
| **JOSM plugin** `strava-heatmap` (`josm-plugin/`) | Adds *Imagery → Strava heatmap* to add the heatmap (all, ride, run, water or winter, in several colours). Receives the login from the extension and puts it on open heatmap layers right away. Warns when the login expires. |
| **Browser extension** (`browser-extension/`, Firefox + Chrome) | Watches the Strava heatmap cookies in your normal browser. When they change, it sends them to JOSM on this computer through JOSM's Remote Control (`http://127.0.0.1:8111/strava_cookies`). |

```
 Browser (logged in to Strava)                       JOSM
 ┌──────────────────────────┐   cookies changed   ┌──────────────────────────┐
 │ strava.com/maps/global-  │ ─────────────────▶ │ Remote Control :8111     │
 │ heatmap sets CloudFront  │   GET /strava_      │  └ strava_cookies handler│
 │ cookies; the extension   │   cookies?...       │ Strava heatmap layer     │
 │ notices                  │                     │  └ Cookie header updated │
 └──────────────────────────┘                     └──────────────────────────┘
```

## Install

> Test version: for now only on GitHub, not yet in JOSM's plugin list or the browser stores.
> Download the files from the [Releases page](https://github.com/Skinoku/strava-heatmap-for-josm/releases).

**1. JOSM plugin**
1. Download `strava-heatmap.jar`.
2. Copy it into the JOSM plugins folder:
   - Linux: `~/.local/share/JOSM/plugins/`
   - Windows: `%APPDATA%\JOSM\plugins\`
   - macOS: `~/Library/JOSM/plugins/`
3. **Restart JOSM.** JOSM only notices a new plugin file when it starts.
4. Open *Preferences → Plugins*, type `strava` in the search box, tick **strava-heatmap**, and click *OK*.

   <img src="docs/images/josm-preferences-plugins.png" width="560" alt="JOSM Preferences, Plugins tab, filtered on strava, with strava-heatmap ticked">
5. **Restart JOSM again.**

> [!IMPORTANT]
> **Restart JOSM twice**: once after copying the file (so JOSM sees it), and once after ticking it in
> *Preferences → Plugins* (so JOSM loads it). If *Imagery → Strava heatmap* is missing, you skipped a restart.

**2. Browser extension**
- **Firefox**: download the `.xpi` file and open it in Firefox (or drag it onto the window), then confirm.
- **Chrome / Edge / Brave**: download and unzip `strava-heatmap-for-josm-chrome.zip`. Open `chrome://extensions`,
  turn on *Developer mode*, click *Load unpacked*, and choose the unzipped folder. Keep the folder: Chrome
  loads the extension from there.

After installing, click the extension's icon in the browser toolbar (on Chrome, pin it from the puzzle-piece
menu first). Its window shows whether the Strava login and JOSM are both working:

| All working | JOSM not running, or Remote Control off |
|---|---|
| <img src="docs/images/extension-connected.png" width="340" alt="Extension window: Strava logged in, login delivered to JOSM, both dots green"> | <img src="docs/images/extension-josm-not-found.png" width="340" alt="Extension window: Strava logged in, JOSM not found, red dot"> |

**3. Connect them**

In JOSM open *Imagery → Strava heatmap → Setup and status…* and follow the steps:
- enable Remote Control (one button),
- open the Strava heatmap in your browser and log in.

<img src="docs/images/josm-setup-dialog.png" width="640" alt="Strava heatmap setup window in JOSM: enable Remote Control, install the extension, open the Strava heatmap">

The dialog turns green when the login arrives. Then pick *Imagery → Strava heatmap → Add heatmap: …*.

<img src="docs/images/josm-imagery-menu.png" width="640" alt="JOSM Imagery menu, Strava heatmap submenu with Add heatmap entries, Colour, Refresh Strava login and Setup and status">

The login lasts about a day. When it expires JOSM shows a notice with an **Open Strava heatmap** button.
Click it; if you are still logged in to Strava, the new login reaches JOSM by itself.

## Languages

The plugin and the extension are translated into English, Italian, German, French, Spanish,
Portuguese (Brazil), Polish, Russian, Ukrainian, Dutch, Czech, Japanese and Chinese (Simplified).

- **JOSM plugin**: follows the language set in JOSM (*Preferences → Display → Language*).
- **Extension**: follows the browser's language, which by default is the system language.

Anything not translated falls back to English. Corrections are welcome: the plugin's texts are in
`josm-plugin/po/<lang>.po` and the extension's in `browser-extension/src/_locales/<lang>/messages.json`.

## Privacy and permission

- Your Strava password never goes through JOSM or the extension.
- Only four cookies leave the browser: `CloudFront-Key-Pair-Id`, `CloudFront-Policy`, `CloudFront-Signature`
  and `_strava_idcf`. They grant read access to heatmap tiles only. The Strava account session cookie is
  never sent. They go only to `127.0.0.1` (JOSM on the same computer). The plugin filters on the same
  allow-list before storing them in JOSM's preferences.
- JOSM 19700 (current *tested*) writes Remote Control URLs, cookies included, to its log. Newer JOSM hides
  parameters ending in `key`, so the parameter is named `cookie_key`. Avoid pasting the JOSM log into a
  public bug report on 19700 while the login is valid.
- Strava's permission covers tracing into OpenStreetMap only (see the
  [OSM wiki](https://wiki.openstreetmap.org/wiki/Strava)).

## Building

Requirements: JDK 17+, Ant, Python 3 (turns the translations into JOSM's format and zips the extension).

```bash
# JOSM plugin -> josm-plugin/dist/strava-heatmap.jar (downloads lib/josm-tested.jar if missing)
cd josm-plugin
ant            # build
ant test       # cookie parsing checks, and every text translated in po/*.po
ant install    # copy into ~/.local/share/JOSM/plugins, then enable it in JOSM

# Browser extension -> browser-extension/dist/{chrome,firefox}/ and .zip files
cd browser-extension
./build.sh
```

Trying the extension without publishing it:
- **Firefox**: `about:debugging` → *This Firefox* → *Load Temporary Add-on* → `dist/firefox/manifest.json`.
- **Chrome**: `chrome://extensions` → *Developer mode* → *Load unpacked* → `dist/chrome`.

## Settings (JOSM advanced preferences)

| Key | Default | Meaning |
|---|---|---|
| `strava-heatmap.color` | `hot` | Colour used for new layers (also in the menu) |
| `strava-heatmap.min-zoom` / `max-zoom` | `3` / `15` | Zoom range requested from Strava |
| `strava-heatmap.cookies.allowed` | the four cookies above | Allow-list, in case Strava changes cookie names |
| `strava-heatmap.extension-url` | project page | Where *Install browser extension* points |

## License

GPL v3, see [LICENSE](LICENSE).

## Before publishing to the JOSM plugin list and browser stores

- [ ] Collect feedback from GitHub testers (Windows, macOS, Firefox, Chrome).
- [ ] Publish the extension on addons.mozilla.org and the Chrome Web Store. Using "Strava" in the
  name may need adjusting for store trademark rules.
- [ ] List the plugin in JOSM's plugin directory (see
  [JOSM plugin development](https://josm.openstreetmap.de/wiki/DevelopersGuide/DevelopingPlugins)), so
  mappers can install it from *Preferences → Plugins*.
