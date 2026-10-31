# Cluster language: findings and test

Research notes on switching the instrument cluster UI to Russian on a China-market Voyah (H97C platform).
Based on firmware 6.11.1 (`DQ.01.20250906102928.rc1.1.user.f6802h`) unpacked and decompiled on 2026-10-16.
Not yet checked on the car.

## Summary

- The cluster has Russian built in: no language pack has to be built or loaded.
- The head unit settings show the language list (with Russian) and switch the cluster only on export vehicles.
  China-market vehicles get a zh/en switch that does not touch the cluster.
- The cluster language can be switched by any app through the exported cluster service:
  `sendLanguageState("russian", 3)`. A debug action `SET_CLUSTER_LANG` was added for testing.

## Firmware

`update.zip` keeps partition images as `*.patchN` files: zstd frames of 512 MB made with
`zstd --patch-from=/dev/zero` (`tools/update-script.sh`), so they unpack with an all-zero raw-content dictionary of
the frame size. Image MD5 sums are in `android/md5_android_images.txt` and `qnx/md5_qnx_images.txt`.

| Image | Content |
|---|---|
| `la_system`, `la_vendor`, `la_resc` | Android (ext4) |
| `system_la` | QNX system partition (QNX6 power-safe fs, 4 KB blocks) |
| `ifs2_la` | QNX IFS with nested IFS images (display, graphics, audio_camera, video, disk, startup) |

## Cluster side (QNX)

- The cluster HMI (`/usr/bin/gauge`, `point`, `light`) is a Kanzi application; screens are `.kzb` files in
  `/usr/share/theme/<n>/` and `/usr/share/theme/common/`.
- Languages are listed in `/usr/share/theme/common/languageconf` (`languageconf_h97x` for H97X):

  ```
  #active: built-in languages that need no loading  nativepkg: built-in languages to load
  0=chinese:active
  1=english:active
  2=russian:active
  3=german:active
  4=arabic
  ...
  ```

- The stock kzb files contain Russian strings (about 935 in the main gauge screens: warnings, driving modes,
  tire pressure, etc.).
- `liblanguagepkg.so` keeps the selected language in PPS `/var/pps/cluster/language` (`selectlanguagelist`,
  `defaultlanguage`).
- Languages that are not built in come as packages under `/res/language/pkg_a|pkg_b` (A/B slots, index file
  `/res/language/languageInfo`). `updatemgr` receives them from the head unit into `/res/tmp_resource_package.zip`,
  checks the SHA-256 from `languageInfo.json` inside and unzips. A package holds a localization `.kzb`, which can
  only be made with Kanzi Studio and the original HMI project.

## Head unit side (Android)

### Settings language menu

`com.qinggan.app.setting`, `DisplayFragment`:

```java
if (AppCommonUtils.isOverSeaVehicle()) {   // H97X, H97Y, H56X, H56Y, H56Z
    llOverseaLanguageRoot.setVisibility(VISIBLE);  // language list from the app config
    llLanguageRoot.setVisibility(GONE);
} else {
    llOverseaLanguageRoot.setVisibility(GONE);
    llLanguageRoot.setVisibility(VISIBLE);         // zh / en switch
}
```

The vehicle type comes from `VehicleHelper.getVehicleTypeID()` (134 = H97C). The language list is
`res/raw/setting_release_config*.json`; for H97C the default `setting_release_config.json` has zh, en, ru and de
visible. Overlays change resources only, so they cannot bring the list on a China-market vehicle.

`isOverSeaVehicle()` is used in 40+ places of the Settings app, including cloud server selection
(`QGRetrofit`, `DataCenterTSP`), login and privacy: it must not be forced to `true` globally.

On export vehicles choosing a language in the list does:

1. `LocaleUtils.updateLanguageFor8155(new Locale(lang))` - system locale;
2. `MultiLangManagerExtKt.changeClusterLanguage(lang)` -> `sendLanguageState(<cluster name>, 3)`;
3. `QGSettings.System system_language_setting` = index from `LANG_CODE_QGSETTING_VALUE_MAP` (ru = 3).

Language codes map to cluster names in `LanguageMapKt.LANG_CODE_MAP` (`ru` -> `russian`, `en` -> `english`,
`zh` -> `chinese`, `de` -> `german`, ...).

### USB language import (export vehicles only)

`module/display/multilang` of the Settings app imports languages that are not built in (built-in ones are skipped):
P gear, USB drive, 100 MB free. File in the drive root `Res*--<md5>.zip`, where
`md5 = md5(md5(file) + "Voyah")`, with `zipFiles/values.json` (`{"config":[{"lang":"xx","desc":"..."}]}`),
`cluster_lang.zip` (sent to the cluster), overlay `*.apk` (installed and enabled) and optional
`HTMLResources.zip`.

### Cluster service call

`com.qinggan.cluster` `IInstrumentClusterManagerService`, `TRANSACTION_sendLanguageState = 23`
(`FIRST_CALL_TRANSACTION + 22`), parcel `writeString(language)`, `writeInt(type)`:

| type | Meaning | Answer (`SEND_LANGUAGE`, ordinal 29) |
|---|---|---|
| 1 | language list (import) | 1 ok, 2 fail |
| 2 | default language (import) | 3 ok, 4 fail |
| 3 | switch | 5 ok, 6 fail |

`VoyahInstrumentCluster.processSendLanguageStateCmd` sends it over the cluster socket (`0x0A 0x10 ... 0x6E 0xA1`,
type in byte 6, name length in byte 13, name from byte 15). The service does not resend the language by itself
on start.

## Added for the test

- `ClusterClient.switchLanguage(language)`: transaction 23 with type 3.
- `ClusterMediaBridge.switchClusterLanguage(language)`; the answer is logged from `onClusterStateChanged`
  (`ClusterCategories.STATE_SEND_LANGUAGE`, `LANGUAGE_SWITCH_SUCCESS`, `LANGUAGE_SWITCH_FAIL`).
- Debug action `ru.voboost.clustermedia.SET_CLUSTER_LANG` (extra `lang`, default `russian`) in
  `DebugCommandReceiver` and the manifest.

Test:

```
adb logcat -s ClusterMediaBridge VoyahInstrumentCluster
adb shell am broadcast -a ru.voboost.clustermedia.SET_CLUSTER_LANG --es lang russian -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
adb shell am broadcast -a ru.voboost.clustermedia.SET_CLUSTER_LANG --es lang english -n ru.voboost.clustermedia/.cluster.DebugCommandReceiver
```

| Log | Meaning |
|---|---|
| `Cluster language russian requested` | the call reached the service |
| `Cluster language switched` | the cluster accepted it |
| `Cluster language switch failed` | the cluster refused (possibly a China-market check on the QNX side) |
| no answer | check `VoyahInstrumentCluster` lines (`processSendLanguageStateCmd`) |

## Open questions and next steps

- Does a China-market cluster accept the switch, and how complete is its Russian?
- Is the language kept over a restart? If not: a config option with the language, sent on `onClusterConnect(true)`.
- Optional: a Frida agent for the Settings process that shows the export language list in `DisplayFragment`
  (show `llOverseaLanguageRoot`, hide `llLanguageRoot`, call `initLangView()` and `MultiLangManager.getInstance()`)
  instead of forcing `isOverSeaVehicle()`. Choosing Russian there also sets the system locale to `ru`: the seven
  apps translated by RuVoyah have their own stock `values-ru`, which would then win over the overlays, so the
  overlays would need a `values-ru` copy.

## Follow-up: the exact signals

See `CLUSTER_LANGUAGE_SIGNALS.md` for the wire-level spec. The short version:

- The cluster switch the service already uses is IVCDIF message `0x6EA1`, language type byte 6 = 3, the name
  is sent as plain UTF-8 (chunked at 100 bytes) and must be the cluster name `russian`, not the locale code `ru`.
- The reason a switch does not stick is a **second path**: the MM broadcasts the head unit's system locale on
  CAN, signal `HUM_LANGUAGE_SET` = `ivi_languageSet`, CAN id `110` (0x6E), bytes 48..49.
  The cluster re-applies it, so the switch is reverted unless the head unit locale is Russian too.
  **Correction (2026-10-21): on H97C the CAN value is NOT the rich enum.**
  `DongfengH97CCanBusComponentImpl` uses `BaseCanBusComponent.getSystemLanguage()`, which returns
  `Locale.CHINA.equals(l) ? 0 : 1` - only Chinese or "not Chinese". The rich enum with `ru=6`
  (`parseLanguageConfig()`) belongs to the export H97 path, not to H97C.
  **Consequence: the H97C cluster can only ever be driven to the English slot over CAN.**
  The Russian index is unreachable that way, which is exactly why the practical plan is to put the
  Russian text into the English resources and leave the head unit on English.
- The MM's zh/en switch does NOT talk to the cluster; only the export language list does, and that list is
  hidden on a China-market H97C. So on this vehicle the language reaches the cluster over CAN.

## The English slot in the `.kzb` bundles (2026-10-21)

Since the H97C can only select Chinese or English, the English strings are the ones the cluster
renders. They are identifiable deterministically:

- A `.kzb` stores the localized values as per-language **blocks** in the order
  `zh, en, zh, ru, zh, ar, zh, fr, zh, de ...` - each language block sits right after a Chinese one.
  The English block is therefore the **first Latin-script block with >= 8 values**.
  (The bundle also carries an explicit language-name table around 0xF200 - neutral, english, chinese,
  russian, arabic, danish, ... 24 names - but the block order is NOT that table's order.)
- Extract a value as the UTF-8 text between `res-text:///` and the next **NUL**. The u16 length field
  is wrong for some records (a numeric key shifts the frame) and is what made the strict parser emit
  garbled values in `ignoffstate` and `mainpoint`.
- Latin-script languages are not separable by script, so a word-level detector is needed: a value is
  foreign if it contains a marker word of another Latin language, English if it contains an English
  word. In `light_normal` the block rule alone swallowed 6 French values.
- **Proof:** the key sets of the English and the Russian block overlap by 225/226 (99.6 %) in
  `gauge_normal` and `gauge_classic`, and 377/382 (98.7 %) in `ignoffstate`.

Result: 3798 English strings in 13 of the 17 bundles - gauge themes 566 each (0/1/3/4/5),
`2/gauge_digital` 274, `common/kanzi-hmi-ignoffstate` 567, `common/kanzi-hmi-mainpoint` 33,
point themes 17 each, `0/light_normal` 9. No English at all in `2/point_digital`,
`kanzi-hmi-animation`, `kanzi-hmi-themebg`.

Tooling (session scratch dir): `english_block3.py` (block rule), `en_detector.py` (word detector),
`english_map.py` -> `english_map.tsv` (bundle, byte offset, value).

## The `.enru.kzb` package: russian in the ENGLISH slot (built 2026-10-21)

Since the cluster can only be driven to the english slot, the russian text was written INTO that
slot. 14 bundles, **3823 strings replaced, 0 english strings left in the english slot**, all bundles
verified OK. Package: `firmware/docs/CLUSTER_ENRU_PACK.zip` (~94 MB) with
`enru_bundles/*.enru.kzb`, `CLUSTER_ENRU_REPORT.tsv` and `DEPLOY.txt`.

- The theme `.kzb` has **no per-value id**: the values of every language sit in one contiguous
  segment, separated by the chinese source strings (`[zh][en][zh][ru][zh][ar]...`). The english
  and russian segments are **not index-parallel** - a positional alignment drifts, so the russian
  text is found by TEXT, not by index.
- The russian text comes from the KZBF bundles, which keep one section per locale and therefore
  give a clean EN -> RU dictionary by id (427 pairs). That russian text is then located in the
  theme's own russian segment by exact or prefix match, because the OEM shortened some russian
  strings to fit the cluster zone - the short form is the correct one there.
- 386 of the 393 unique english texts of the gauge theme are covered by the dictionary; the rest
  are hand written.
- **A russian locale section can hold the CHINESE source** for the ids the OEM never translated -
  the dictionary must be filtered by Cyrillic, or chinese text lands in the english slot.
- 4 of the 17 bundles are KZBF despite the `.kzb` name (`0/light_normal`,
  `common/kanzi-hmi-animation`, `common/kanzi-hmi-ignoffstate`, `common/kanzi-hmi-mainpoint`) -
  dispatch on the magic, not the extension.
- **Font safety**: the only non-chinese fonts in the bundle are Roboto-Regular/Medium and there is
  no `/Styles/ru`, so the OEM already renders russian with Roboto - Cyrillic in the english slot
  renders correctly.
- The original `.kzb` files are untouched; the `.ru.kzb` packages (russian SLOT) remain as the
  alternative that needs a language switch.

