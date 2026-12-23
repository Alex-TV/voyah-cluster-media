# Voyah Cluster Media

Shows the track playing in any media app (Yandex Music, Spotify, etc.) on the Voyah instrument cluster.
Track data comes from the standard Android media session API; the list of apps is set in the config.

Two independent outputs:

| Output | How | Needs |
|---|---|---|
| Text: title, artist, album, play/pause | `updateMediaSrcInfo` of `com.qinggan.cluster` -> native cluster media card | nothing (service is exported, no package check) |
| Cover card | own activity on the cluster virtual display "Cluster-Media-Display" (category `qg.car.cluster.MEDIA`) | Frida agent `cluster-media-mod` from voboost-script (experimental) |

The cluster protocol (`MediaSrcInfo`) has no image field, so the cover can only be shown by drawing
it on the media virtual display, the same way Baidu navi shows the map.

## Install

```
./gradlew assembleDebug
scripts\install.bat
```

`install.bat` (uses `adb` from PATH or `adb.exe` next to it):

- installs the APK;
- grants media session access (notification listener);
- enables the accessibility service that reads navigation app screens;
- grants usage access (is the navigation app running);
- resets size overrides of the cluster navigation display;
- marks the Baidu map (DuerOS) user agreement as accepted (`scripts/accept-navi-agreement.sh`, needs root adb):
  a firmware update resets it and the launcher map card asks to accept it.

```
adb shell cmd notification allow_listener ru.voboost.clustermedia/ru.voboost.clustermedia.media.MediaListenerService
adb shell settings put secure enabled_accessibility_services ru.voboost.clustermedia/ru.voboost.clustermedia.navi.ScreenNaviService
adb shell settings put secure accessibility_enabled 1
adb shell appops set ru.voboost.clustermedia GET_USAGE_STATS allow
```

The system starts the app on boot by itself once access is granted. The launcher icon opens a status screen.

## Config

Bundled `assets/config.json`, overridden by
`/storage/emulated/0/Android/data/ru.voboost.clustermedia/files/config.json`:

```json
{
    "packages": ["ru.yandex.music", "com.spotify.music"],
    "text": { "enabled": true, "source_type": "NetworkMusic" },
    "cover": { "enabled": true }
}
```

| Field | Meaning |
|---|---|
| `packages` | apps to mirror; empty list = any app |
| `text.enabled` | send track text to the native cluster media card |
| `text.source_type` | `MediaSrcType` name reported to the cluster (`NetworkMusic`, `A2DP`, `USB`, ...) |
| `cover.enabled` | start the cover card on the cluster media display |

Restart after changing the config: `adb shell am force-stop ru.voboost.clustermedia` (the listener is rebound automatically).

## Navigation hints

Turn-by-turn hints of navigation apps go to the cluster (`updateNaviInfo`: arrow, distance, street).
Adapters are set per app in `navi.apps` of the config (Yandex Maps and Yandex Navigator are bundled):

| Field | Meaning |
|---|---|
| `package` | navigation app |
| `maneuver_view` | id of the arrow ImageView in the notification custom view |
| `distance`, `road` | notification extras with the distance ("310 м") and the street |
| `icons` | arrow drawable name in the app -> Baidu maneuver code (see voboost-voice `baidu_turn_kinds.html`) |
| `screen` | view ids of the maneuver panel on the app screen: `maneuver_image`, `distance`, `unit`, `road` |

Two sources, switched automatically (`NaviHub`):

- the app is in background: its navigation notification (Yandex: Settings -> Navigation ->
  "Подсказки в фоновом режиме");
- the app is open on any display: its screen, read by the accessibility service `ScreenNaviService`.

Without both the hint is switched off after 1.5 s. Arrows are recognized by shape: the arrows listed in `icons`
are loaded from the installed app and compared with the notification image or a screenshot of the panel arrow
(`ManeuverMatcher`, log tag shows the closest arrow and its distance).

The accessibility service is enabled by `install.bat`:

```
adb shell settings put secure enabled_accessibility_services ru.voboost.clustermedia/ru.voboost.clustermedia.navi.ScreenNaviService
adb shell settings put secure accessibility_enabled 1
```

Previous values on the car: `com.qinggan.visiblesay/com.qinggan.visiblesay.VisibleSayService` and `0`.

The cluster draws the hint text with its own firmware font: Cyrillic has wide letter spacing there.

Testing without a route:

```
adb shell am broadcast -a ru.voboost.clustermedia.NAVI_TEST --ei icon 3 --ei distance 300 --es road Street -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
adb shell am broadcast -a ru.voboost.clustermedia.NAVI_OFF -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
```

## Navigation app on the cluster

When the cluster opens a navigation window (`NAVI_FULL` or `NAVI_SMALL`, switched in the car settings), the app from
`navi.cluster_app` is moved to "Cluster-Navi-Display" and reported ready, if it is running (open or minimized).
When the window is closed it comes back open, after 1 s, to the display it came from (main display if unknown).
The app keeps running on the head unit; the cluster has no touch input.
Closed (force-stopped) while there, by the voboost-dock close button or in the app settings, it is not started
again: the navigation window is closed so the cluster goes back to its default view.

The display keeps its full 1920x720 size (`install.bat` resets overrides): the edges of the app are under the
cluster side panels, but narrowing looked worse. Experiments and ideas: [docs/CLUSTER.md](docs/CLUSTER.md).

## Navigation app on the launcher map card

Needs the voboost-script `map-widget-mod` agent in the launcher: it creates the virtual display "widget" on the
right card of the home screen (stock Baidu map card) without Baidu Navi.

The app from `navi.widget_app` (empty: off) is moved to that display when it is running but not visible on any
display (minimized), so the card shows the live map. Open on a head unit screen or moved to the cluster
(`navi.cluster_app`) it is left alone. A tap on the card (`MAP_WIDGET_TAP` to `.cluster.MapWidgetReceiver`) moves
it to the main screen. The agent hides the card placeholder while the app is there (`MAP_WIDGET_STATE`).
Needs the accessibility service (windows of all displays) and usage access, like the cluster move.
The check runs right away on window changes: the app should reach the card before the system stops it.
Taken off the card in another way (voboost-dock, the launcher icon) and minimized again, it is moved back too:
a stopped app is not on the card, where it would stay visible.
Closed (force-stopped) on the card, it is not started again: the card shows its placeholder until the app is
opened by hand. The system `PACKAGE_RESTARTED` broadcast tells about the close: a force-stopped app reports no
"destroyed" usage event, its earlier events are ignored from then on.
Set `"smallest_width": 720` for the app in the `app-viewport-mod` config, otherwise Yandex Maps is relaunched
on every move between the head unit, the cluster and the card.
Details: voboost-script `docs/MEDIA_CARD_AND_MAP_WIDGET.md`.

## Notification log (research)

Records notifications of navigation apps to find out the format of maneuver hints
(`notification_log` in the config, on by default for Yandex Maps, Yandex Navigator and Google Maps).
For each update it stores all extras, icons, and for custom layouts a rendering as in the notification shade
plus every visible text and image.

```
adb pull /storage/emulated/0/Android/data/ru.voboost.clustermedia/files/notiflog .
python scripts/notiflog_report.py notiflog/<session>
```

Open `notiflog/<session>/report.html`. Images are named by content hash: the same arrow gives the same file.

In Yandex Maps / Navigator enable Settings -> Navigation -> "Подсказки в фоновом режиме" (background hints),
start a route and minimize the app: hints are only posted while the app is in background.

Technical details of the cluster service, displays and all findings: [docs/CLUSTER.md](docs/CLUSTER.md).

## Cover card handshake

1. The cluster service creates "Cluster-Media-Display" and reports activity state for `qg.car.cluster.MEDIA`;
   the app calls `startClusterActivity` and `ClusterCardActivity` is launched on that display.
2. The cluster requests the media window (`setPresentationState(MEDIA_SMALL, 1)`, socket cmd 0x81);
   when the card is visible the app calls `notifyReadyToShow(MEDIA_SMALL)`.

The service only reports "media ready" to the cluster when the stock app `com.qinggan.instrumentcard`
(`/vendor/app/InstrumentScreen-release-signed`) registers, and only when the user is logged in. The stock app
runs on this firmware, so the signal is normally sent anyway. The Frida agent `cluster-media-mod`
(inject into `com.qinggan.cluster`) also makes the service treat this app as the stock media card.

The cluster shows only a small window of the 1920x720 media display, inside the left dial. The card is placed
there by `CardWindow`, using the stock `PanelView` geometry for the cluster theme (`ClusterState.THEM_MODE`,
read via `getClusterState`): simple 574x464 at 66,200; classic 466x466 at 129,209; white 477x506 at 65,154;
golden 446x416 at 90,122.

The card looks exactly like the stock one: `StockCard` loads `com.qinggan.instrumentcard` with its code
(`createPackageContext` with `CONTEXT_INCLUDE_CODE`), inflates its own layouts (`layout_panel_media_music_<theme>_view`,
`layout_panel_no_media_<theme>_view`) and background `ic_bg_<theme>`, and fills the views by id: round cover or the
theme default disc, track, artist, pause icon, progress ring. Without the stock package a simple own card is shown.

The stock card starts later at boot and covers ours on the same display; our card is brought to front again when the
stock one reports MEDIA visible and on each MEDIA_SMALL open request.

Manual testing:

```
adb shell am broadcast -a ru.voboost.clustermedia.SHOW_CARD -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
adb shell am broadcast -a ru.voboost.clustermedia.HIDE_CARD -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
adb shell am broadcast -a ru.voboost.clustermedia.RESEND -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
adb logcat -s ClusterMediaBridge ClusterClient MediaListenerService InstrumentClusterService VoyahInstrumentCluster
adb shell dumpsys display | findstr Cluster-
```

## Related projects

- [voyah-dock](https://github.com/Alex-TV/voyah-dock): app dock for the head unit
- [voyah-cluster-l10n](https://github.com/Alex-TV/voyah-cluster-l10n): Russian translation of the instrument cluster
- [voboost-script](https://github.com/Alex-TV/voboost-script): Frida agents

## License

[PolyForm Noncommercial 1.0.0](LICENSE): free for noncommercial use, commercial use needs a separate permission.
It covers the code of this project, not the firmware of the car.
