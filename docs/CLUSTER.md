# Cluster integration: how it works and findings

Technical notes for Voboost Cluster Media on the Voyah H97C head unit (Android 11, SDK 30, Qualcomm SA8155)
with the `com.qinggan.cluster` instrument cluster service. Written after on-car experiments on 2026-10-10/11.

## Cluster service

`com.qinggan.cluster` (`InstrumentClusterService`, `/system/priv-app/InstrumentClusterService-release`) is a
system app (uid 1000). Its binder `IInstrumentClusterManagerService` is exported without permissions and does not
check the caller package for most calls. Transaction codes (`IBinder.FIRST_CALL_TRANSACTION + n`):

| n | Call | Used for |
|---|---|---|
| 1 | `startClusterActivity(Intent)` | start an activity on the cluster display of the intent category |
| 3 | `requestPresentation(category, state)` | debug SHOW_CARD / HIDE_CARD |
| 4 | `notifyReadyToShow(category)` | answer to a presentation request |
| 5 | `setClusterState(ClusterState, int)` | navigation view theme (`NAVI_SHOW_THEM`, ordinal 15) |
| 6 | `getClusterState(ClusterState)` | cluster theme (`THEM_MODE`, ordinal 8) |
| 7 | `updateMediaSrcInfo(MediaSrcInfo)` | track text on the native media card |
| 10 | `updateNaviInfo(NaviInfo)` | turn-by-turn hint |
| 18 / 19 | `registerCallback` / `unregisterCallback` | events from the cluster |

Never call requestExtractLog, requestUpgrade, switchToRecoveryMode, restoreFactory, factoryUpgrade or
requestFactoryMode (stock `TRANSACTION_*` 13, 15, 16, 17, 18, 21).

### Displays

The service creates private virtual displays (`FLAG_PRIVATE`, owner uid 1000), 1920x720 at 160 dpi, rendered into
SurfaceViews of its own activity on the physical cluster display:

| Name | Category | Presentation windows |
|---|---|---|
| Cluster-Media-Display | `qg.car.cluster.MEDIA` | `MEDIA_SMALL` |
| Cluster-Navi-Display | `qg.car.cluster.NAVI` | `NAVI_FULL`, `NAVI_SMALL` |
| Cluster-NaviAR-Display | `qg.car.cluster.NAVI_AR` | |
| Cluster-Black-Display, Camp, Contacts... | | |

Only the owner may start activities on a private display, so other apps go through `startClusterActivity`
(the service starts them with its own identity). Display ids change when the service restarts: look displays up
by name (`dumpsys display`).

### Presentation handshake

1. The cluster asks for a window over its socket (cmd 0x81) -> callback `setPresentationState(category, 1)`.
2. The app that draws it answers `notifyReadyToShow(category)`; without an answer the cluster closes the window
   after 60 s (`state 2`).
3. Closing (switching the cluster view) -> `setPresentationState(category, 2)`.

"Media ready" (`syncReadyState(MEDIA, 1)` to the cluster) is sent only when a whitelisted package registers its
callback: the stock media card `com.qinggan.instrumentcard` (`/vendor/app/InstrumentScreen-release-signed`) does
it itself, so on this firmware it is sent without our Frida agent. The agent `cluster-media-mod` (voboost-script)
spoofs our package as the stock card, but frida-inject attaches ~5 s after the service starts while our app
registers after ~2 s, so the spoof misses the boot registration. Do not detach Frida from `com.qinggan.cluster`
(the process crashes) and do not use `Java.choose` there (crash in `Heap::GetInstances`).

## Cover card (media display)

The cluster shows only a small window of the media display, inside the left dial. Geometry of the stock
`PanelView` (H97C) per cluster theme: simple (1) 574x464 at 66,200; classic (2) 466x466 at 129,209;
white (4) 477x506 at 65,154; golden (5) 446x416 at 90,122.

`StockCard` loads `com.qinggan.instrumentcard` with its code (`createPackageContext(INCLUDE_CODE | IGNORE_SECURITY)`)
and inflates its own layouts, so the card is identical to the stock one. The stock card starts ~20 s after ours at
boot and covers it on the same display; it reports MEDIA visible on resume, and our card is brought to front again
on that and on every `MEDIA_SMALL` open.

The stock semibold font (DFP King Gothic GB) has full-width Cyrillic glyphs, so Cyrillic titles use
`sans-serif-medium`.

## Turn-by-turn hints

`updateNaviInfo` reaches the cluster without any "navigation ready" state. Fields used by the service:
`guideState` (GUIDING 5 shows, ROAM 7 switches off), `tbtIconId` (raw Baidu maneuver code, table in
voboost-voice `baidu_turn_kinds.html`), `nextDistance` (meters, formatted by the service), `turnRoadName`.
The service caches the hint and sends only changes: after ROAM the same hint must be preceded by a different one
(icon 0), otherwise it never reaches the cluster. The cluster renders the text with its own firmware font, where
Cyrillic is wide; this can't be changed from the head unit.

Sources (`NaviHub`, off after 1.5 s without both):

- notification of the navigation app while it is in background. Yandex Maps: `android.title` "310 м",
  `android.text` street, arrow image `nextManeuverViewTinted` in the custom view; only with
  "Подсказки в фоновом режиме" and only while the app is not on screen;
- screen of the app while it is open on any display (`ScreenNaviService`, accessibility): Yandex view ids
  `text_maneuverballoon_distance`, `text_maneuverballoon_metrics`, `text_nextstreet`, arrow
  `image_maneuverballoon_maneuver` taken from a screenshot (`takeScreenshot`, API 30).

Arrows are recognized by shape (`IconFingerprint`: 24x24 cells of the opaque or bright part): the drawables
`context_ra_*` are loaded from the installed Yandex APK and the closest one within 90 differing cells wins.
Measured distances: 11-24 for correct arrows.

The accessibility service list on the car contained the stock `com.qinggan.visiblesay` with accessibility off;
the installer replaces the list with ours only so that service stays off.

## Navigation app on the cluster

On `NAVI_FULL` / `NAVI_SMALL` open the app from `navi.cluster_app` is started on Cluster-Navi-Display through
`startClusterActivity` (category `qg.car.cluster.NAVI`); Android moves its existing task there. On close it is
moved back after 1 s (switching full <-> small keeps it there) with a single `startActivity` and
`setLaunchDisplayId`.

- The app is moved only if it is running (usage events, `GET_USAGE_STATS` app op).
- It comes back open on the display it came from; minimized or unknown -> main display.
  Hiding it again (home screen started after it) blinks; `startActivities` with app + home does not move the task
  at all and left the app on the cluster display (the launcher side panel then seemed dead: its buttons opened
  the app on the invisible display).
- The app keeps running on the head unit; the cluster only receives the picture. No touch input there.

### Day / night colors

The cluster draws its navigation view in day or night colors by `setClusterState(NAVI_SHOW_THEM, 1 day / 2 night)`
(`ClusterState` is in `/system/framework/QGAPI.jar`). The stock Baidu navigation (`dueros`,
`InstrumentClusterActivity.setSystemDayNight`) sends it when its cluster map loads and when its map theme changes;
with the theme "follow system" it uses `persist.sys.qg.currenttheme`: `simple` (light) -> day, anything else
(`default`, `golden`...) -> night. We send the same from that property on every navigation window open, on
connect and on `action.qg.theme.changed` (broadcast of the settings app after the property is written). The map picture itself is still drawn by the navigation app with its own theme.

### Visible area experiments

The cluster shows the middle of the navigation display; its side panels with a fade cover the rest.

| Logical size (`wm size WxH -d <id>`) | Result |
|---|---|
| 1920x720 (default) | map fills the cluster; app panels at the screen edges (maneuver, ETA) are under the side panels. Looks best, kept |
| 1000x720 | whole app UI visible, black bar on the left, bottom ETA under the cluster status bar |
| 1300x720 | better, but the picture looks shifted: cut on one side more than on the other |

Android centers a narrowed logical display in the physical one, so the shift comes from the cluster window
itself not being centered. Narrowing can't add an offset; possible next steps:

- measure the exact visible window with the ruler (`CalibrationActivity`, broadcast `CALIBRATE`). Two attempts
  failed: the cluster switched itself to `MEDIA_SMALL` 6-7 s after the ruler appeared (cluster socket cmd 0x81),
  probably because of the second `notifyReadyToShow` into an already open window; retry without it;
- for an exact position: an own activity on the navigation display hosting an own `VirtualDisplay` of the
  wanted size in a SurfaceView at the wanted offset, the app started on that display (owner may launch there).

The bottom ~100 px are always under the cluster status bar. `wm size` overrides are reset by `install.bat`.
