# Instructions

How to build, install, test and work on Energy Watch. See `README.md` for what the app does and its limits.

## Prerequisites
- Android Studio with Android SDK Platform 36
- JDK 17 or newer
- A Wear OS 3+ watch (Galaxy Watch) and an Android phone with Health Connect and Samsung Health

## Build
```sh
./gradlew :app:assembleDebug :phone:assembleDebug
```
Outputs:
- Watch: `app/build/outputs/apk/debug/app-debug.apk`
- Phone: `phone/build/outputs/apk/debug/phone-debug.apk`

Build both on the same machine so they share the debug signing key. The watch only accepts sleep from a companion signed with the same key.

## Install
Watch:
1. Turn on developer options and wireless debugging on the watch.
2. `adb pair WATCH_IP:PAIR_PORT`, then `adb connect WATCH_IP:DEBUG_PORT`.
3. `adb -s WATCH_IP:DEBUG_PORT install -r app/build/outputs/apk/debug/app-debug.apk`

*Troubleshooting ADB connection*: If `adb connect` fails or status is `offline`, turn off Bluetooth on the watch (forces direct Wi-Fi), verify same subnet, run `adb kill-server`, forget host on watch, re-pair (`adb pair`), and connect using the IP:port from the main Wireless debugging screen. See `README.md` for the full troubleshooting protocol and script.

Phone:
1. `adb install -r phone/build/outputs/apk/debug/phone-debug.apk`
2. In Samsung Health, turn on Health Connect sharing for sleep.
3. Open Energy Watch Companion, grant sleep read (and background read if offered), then tap Sincronizar agora.

## First run on the watch
1. Grant sensor and notification permissions. Monitoring starts by itself and stays on until you pause it.
2. Set wake time, sleep goal and resting heart rate.
3. Sleep arrives from the phone sync. Use "Registrar sono" only when the phone can't send it.

## Tests
```sh
./gradlew :app:testDebugUnitTest :phone:testDebugUnitTest
sh test-model.sh
```
Watch (`app/src/test`):
- `EnergyModelUnitTest`: score formula, load, freshness, nap boost
- `RulesTest`: bedtime, quiet hours, alert timing, check-in and sleep expiry, sleep import decisions, nap plan, sleep onset and ring, monitoring restart, watch texts
- `StateTest`: midnight reset, "Apagar dados", score from saved values (Robolectric)
- `SleepReceiverTest`: applying sleep from the phone, old syncs ignored, manual entry priority (Robolectric)
- `MonitoringTest`, `MonitorServiceTest`, `HeartListenerTest`, `AlarmReceiverTest`: automatic start, pause, self-restart, fallback service (Robolectric)
- `ChecksTest`: low-energy, pause, bedtime and nap reminders (Robolectric)
- `AlarmTest`, `SmartAlarmServiceTest`, `NapTest`, `WakeActivityTest`: smart alarm and naps (Robolectric)
- `CommandsTest`, `StatusPublisherTest`, `MainActivityTest`: phone commands, status sent to the phone, watch screen (Robolectric)

Phone (`phone/src/test`):
- `SleepRulesTest`: session selection, awake-stage subtraction, permission handling
- `SleepSyncTest`: full sync with a fake Health Connect and a fake watch: pages, payload, permissions
- `SleepWorkerTest`: success, retry, 30-minute schedule (Robolectric + WorkManager testing)
- `DashboardTest`: status parsing, dashboard texts, monitoring and nap card, watch commands
- `MainActivityTest`: phone screen with fake Health Connect and watch (Robolectric)

The first run downloads Robolectric's Android runtime, so it needs network once.

Reports: `app/build/reports/tests/testDebugUnitTest/index.html` and `phone/build/reports/tests/testDebugUnitTest/index.html`.

Hardware behaviour (sensors, notifications, Health Connect, Data Layer) still needs the device checklist in `README.md`.

## Making changes
1. Put new decision logic in `Rules.java` (watch) or `SleepRules.kt` (phone) as pure functions. Test Android wiring with Robolectric.
2. Write a failing test for it first, then the code.
3. Run the tests and both builds.
4. Update `README.md` if the behaviour changes.

More detail for coding agents is in `AGENTS.md`.
