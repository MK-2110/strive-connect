<div align="center">

# ⌚ Strive Connect

**My smartwatch lost its app, so I built one.**

A native Android companion for the Wings Strive 300 over Bluetooth Low Energy.

![Kotlin](https://img.shields.io/badge/Kotlin-2.0-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack_Compose-Material_3-4285F4?logo=jetpackcompose&logoColor=white)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)

<img src="docs/images/strive_4screens.png" alt="Design mockups of the scan, home, watch designer and device explorer screens" width="640">

<sub>Design mockups of the app. Independent personal project, not affiliated with Wings.</sub>

</div>

## What works

| Feature | Status |
|---|---|
| BLE scan and connect | ✅ Tested on the watch |
| GATT service and characteristic explorer | ✅ Tested on the watch |
| Battery and firmware reading | ✅ Tested on the watch |
| JSON diagnostic export | ✅ Tested on the watch |
| Time sync, heart rate, SpO2, steps, sleep | 🧪 Built, not yet verified |
| Alarms, step goal, reminders, find my watch | 🧪 Built, not yet verified |
| Phone notifications (`full` build) | 🧪 Built, not yet verified |
| Custom photo on the watch | 🎨 Phone preview only |

Scanning, connecting and inspecting are generic BLE and are not tied to one model.
Watch commands follow the MoYoung-V2 protocol family.

## Safety
- No firmware, update or shutdown commands.
- Characteristic writes are limited to an allow-list of known commands.
- No account, no cloud. Data stays on the phone.

## Build

Needs JDK 17+ and Android SDK 35. Open the folder in Android Studio, or:

```bash
./gradlew testLiteDebugUnitTest assembleLiteDebug
```

`lite` has no notification access. `full` adds a notification listener to forward messages to the watch.

## Project layout

```
app/src/main/java/com/mk/striveconnect/
  core/       BLE scanner, GATT manager, permissions, database
  features/   dashboard, scanner, gatt, sync, health, controls, watch, ...
  ui/         theme and components
webtest/      Web Bluetooth page for trying commands from Chrome
```

## How it was built
Read the watch's services first, learned the protocol family from
[Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge), tried commands with Web Bluetooth, then built the app,
with Claude Code as an AI pair programmer.

## Credits
Protocol knowledge comes from the open-source [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) (AGPL-3.0)
and [DaFup](https://github.com/VicGuy/DaFup) (GPL-3.0) projects.

## License
Copyright (C) 2026 Mithun Kumar N. Licensed under the [GNU AGPL v3.0](LICENSE).
