# Cluster language: the exact signals

Companion to `CLUSTER_LANGUAGE.md` (background). This file is the wire-level
spec of both paths that can set the instrument cluster language, and the
reason a switch request from the media service does not stick.

Nothing here has been changed in the service - this is research only.

## Summary

There are **two independent paths** to the cluster language, and they use
different value encodings:

| Path | Transport | Value | Who sends it |
|---|---|---|---|
| A. cluster service | IVCDIF socket, message id `0x6EA1` | language NAME, e.g. `russian` | any app via `com.qinggan.cluster` |
| B. CAN broadcast | CAN id `110` (0x6E), bytes 48..49 | language CODE, `ru` = 6 | MM (CanBusService) |

**Path B is the one that overwrites path A.** The MM broadcasts the head
unit's current system locale on CAN; the cluster knows that signal as
`ivi_languageSet` and re-applies it. So a language switch sent over the
cluster socket is accepted and then reverted to the head unit's locale.

## Path A - cluster service (what the media service already uses)

### Binder call

`com.qinggan.cluster` / `IInstrumentClusterManagerService`:

```
TRANSACTION_sendLanguageState = 23          (= IBinder.FIRST_CALL_TRANSACTION + 22)
parcel: writeString(language)
        writeInt(type)
```

`type`:

| value | meaning |
|---|---|
| 1 | language list (import) |
| 2 | default language (import) |
| 3 | **switch** |

Answer: `ClusterState.SEND_LANGUAGE` (ordinal 29) with state
`5` = ok, `6` = fail.

### Wire frame

`VoyahInstrumentCluster.processSendLanguageStateCmd(String, int)` builds
one 117-byte (0x75) frame per chunk and pushes it with `sendSocketCtl`.
The frame is zero-filled and only these bytes are set:

| byte | value | meaning |
|---|---|---|
| 0 | `0x0A` | header |
| 1 | `0x10` | header |
| 2..3 | `0x00` | |
| 4 | `0x6E` | message id hi |
| 5 | `0xA1` | message id lo -> **0x6EA1** |
| 6 | languageType | 1 / 2 / 3 |
| 7..11 | `0x00` | |
| 12 | sCount | incrementing counter, wraps at 0xFF |
| 13 | dataSize | number of name bytes in THIS frame |
| 14 | chunkNo | 1-based chunk index |
| 15..114 | payload | name bytes, zero padded |
| 115 | `0x00` | fixed |
| 116 | `0x0D` | fixed |

Chunking: the name is split into chunks of **100 bytes**; `numChunks =
ceil(dataSize / 100)`. After the last chunk the service calls
`cacheTime(50)`.

### Name encoding

`VoyahUtils.getCodeBytes(String, List)`:

* UTF-8 bytes of the string;
* if the first two bytes are `0xFE 0xFF` (UTF-16BE BOM) they are dropped;
* the bytes are appended in order (pairs, plus the last byte when the
  length is odd).

So the name goes as **plain UTF-8**, no cipher, no byte swap.

### Which string to send

The name is the **cluster** language name, not the Android locale code.
`LanguageMapKt.LANG_CODE_MAP` maps:

```
ru -> russian      en -> english      zh -> chinese      de -> german
```

`russian` is 7 bytes -> one frame, `dataSize = 7`, chunk 1.

## Path B - CAN broadcast (the override)

`DongfengH97CCanBusComponentImpl` (CanBusService, H97C protocol):

* signal `DFVehicleState.HUM_LANGUAGE_SET`, written with
  `IntelByteOrderUtils.setValue(buf, 48, 2, ...)`;
* the frame is `FillCommand(110, buf, len)` -> **CAN id 110 (0x6E)**,
  the "IVI_Set" message;
* the cluster's own signal database (`icmdatatrans` binary) knows the same
  signal as **`ivi_languageSet`** - it is present in the binary but NOT
  published in `etc/icmdatatrans_pps.conf`.

### Value encoding (vehicle language enum)

`parseLanguageConfig()` reads `persist.sys.locale` (fallback
`ro.product.locale`) and maps it:

| locale | code | | locale | code |
|---|---|---|---|---|
| en | 0 | | de | 8 |
| en-US | 1 | | de-DE | 9 |
| zh-CN | 2 | | es | 10 |
| ar | 3 | | es-ES | 11 |
| ar-EG | 4 | | fr | 12 |
| ar-SA | 5 | | fr-FR | 13 |
| **ru** | **6** | | it | 14 |
| ru-RU | 7 | | it-IT | 15 |

Note this enum is **not** the `languageconf` index on the cluster side
(`common/languageconf` has russian = 2). Do not mix them up.

## Who sends what in the stock system

* The MM's zh/en radio switch (`displayLanguageRadioGroup` ->
  `mLanguageHandler`) only changes the system locale. It does **not** call
  `sendLanguageState`.
* The only place the MM sends the cluster a language is
  `DisplayFragment:1741` -> `changeClusterLanguage` -> `sendLanguageState(name, 3)`,
  and that is the **export** language list (`llOverseaLanguageRoot`).
  On a China-market H97C `AppCommonUtils.isOverSeaVehicle()` is false, so
  the export list is hidden and that path is unreachable from the UI.
* Therefore on H97C the head unit language reaches the cluster over
  **CAN** (`ivi_languageSet`), not over the cluster socket.

## Cluster side (QNX)

* The selected language lives in PPS `/var/pps/cluster/language`, attributes
  `current`, `default`, `lang`, `languageInfo`, `defaultlanguage`,
  `currency_symbol` (`liblanguagepkg.so.0.1`).
* `gauge` and `point` link `liblanguagepkg.so.0.1`; `gauge` also carries
  `IVCDIF_MSG_TC_LANGUAGE_INFO_REQ` / `IVCDIF_MSG_TI_LANGUAGE_INFO_RES`
  and `setting_item_language_set_value`.
* **No China-market restriction** was found in `liblanguagepkg.so.0.1` -
  nothing gates the language on the vehicle type.

## The decisive detail: on H97C the CAN signal is BINARY

`BaseCanBusComponent.getSystemLanguage()` - the one the H97C component
uses, because `isH97OverSea()` is false there:

```java
public int getSystemLanguage() {
    Locale l = LocaleList.getDefault().get(0);
    return Locale.CHINA.equals(l) ? 0 : 1;   // 0 = chinese, 1 = not chinese
}
```

So `HUM_LANGUAGE_SET` / `ivi_languageSet` carries **only 0 or 1**:

* `0` - the head unit locale is Chinese
* `1` - the head unit locale is anything else (English, Russian, ...)

The cluster maps that onto its own language index (0 = chinese,
1 = english per `common/languageconf`). **Russian (index 2) is
unreachable through the normal mechanism on this vehicle** - the signal
physically cannot carry it.

`parseLanguageConfig()` with its rich enum (ru = 6) is used only on
H97-over-sea vehicles, not on H97C. So the `ru = 6` row in the table
above does not apply to this car.

## Consequence: which strategy is actually possible

| Strategy | Result |
|---|---|
| set the head unit locale to `ru` | the cluster still gets `ivi_languageSet = 1` -> the **English slot**; and the stock `values-ru` of the RuVoyah apps would override the English-locale overlays. Risk without benefit. |
| send `russian` over the cluster socket | the cluster accepts it and shows Russian, but the next CAN cycle sends `ivi_languageSet = 1` and reverts it |
| **put the Russian text into the ENGLISH slot of the .kzb** | the cluster is in the English slot anyway, and the English strings it renders are the Russian text. Works with the stock switching mechanism, nothing to override, no system change. |

The third one is not a hack on this vehicle: the cluster is *stuck* in the
English slot by the binary CAN signal, so the English slot is the only
place Russian text can live. The visible differences are that the
cluster's own language menu still says "English", and anything not in
the .kzb (numbers, units, formatting, or text coming from a language
package) stays English.

This mirrors what the media service already does for the apps: keep the
system locale, put the Russian text into the resources the system
actually uses.

### Remaining work for the English-slot approach

Inside a .kzb every string is stored once per language, grouped by
language, and the Latin-script languages (english, german, italian,
spanish, french) cannot be told apart by script alone - some German
and Italian strings are pure ASCII ("Modo SREV", "Falla NVS"). The
English group has to be identified structurally:

* the values of a text group appear as a Chinese run followed by the
  translations of the same strings, group by group;
* a translation group has the same length as the Chinese run, which
  allows aligning them;
* the order of the groups follows the `languageconf` order, so the
  English group is the first non-Chinese one.

That mapping has to be built and then validated against a known case
(the 131 OEM Russian strings already patched) before any bundle is
rewritten.

## How to confirm on the car

```sh
# 1. the cluster language state (read only)
#    over FTP on the QNX guest:
GET /var/pps/cluster/language

# 2. the head unit locale
adb shell getprop persist.sys.locale
adb shell getprop ro.product.locale

# 3. what the service sends
adb logcat -s ClusterClient ClusterMediaBridge VoyahInstrumentCluster

# 4. the CAN frame the MM broadcasts (0x6E, bytes 48..49)
#    needs a CAN logger; the value must be 6 for Russian
```

## Open

* Does the cluster apply `ivi_languageSet` immediately, or only on the next
  language reload? If only on reload, a switch over the cluster socket may
  survive until the next CAN cycle.
* Is the language kept over an ECU restart? If not, it has to be re-sent on
  cluster connect.
