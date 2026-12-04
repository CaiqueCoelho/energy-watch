# AGENTS.md

Guidance for coding agents working in this repository.

## What this is
Energy Watch is an experimental wellbeing estimate for Wear OS (Galaxy Watch, API 30+) with a phone companion that imports sleep from Samsung Health through Health Connect. UI text is Portuguese (pt-BR). It is a prototype, not a medical device.

| Module | Language | Role |
|---|---|---|
| `:app` | Java 17 | Watch app: heart-rate foreground service, energy score, alerts, manual sleep entry |
| `:phone` | Kotlin | Companion: reads sleep from Health Connect every 30 min (WorkManager) and sends it to the watch |

Both modules share the application ID `com.caique.energy` and must be signed with the same key so the Wear OS Data Layer delivers between them.

## Key files
- `app/.../EnergyModel.java`: score formula (including the nap boost), heart-rate load, sample freshness.
- `app/.../Rules.java`: pure watch rules (bedtime, quiet hours, low and bedtime alert timing, check-in and sleep expiry, sleep import decision, score log, phone command validation, permission text, monitoring restart, nap plan, sleep onset, nap ring and boost, watch texts).
- `app/.../State.java`: SharedPreferences access, midnight reset, "Apagar dados" (`clearAll`, keeps `paused`), current score.
- `app/.../Monitoring.java`: starts, pauses and resumes automatic monitoring (Health Services passive heart rate, `MonitorService` as fallback).
- `app/.../MonitorService.java`: fallback sticky foreground service with the sensor listener, a "Pausar" action and the once-a-minute check.
- `app/.../Checks.java`: the 15-minute check (score log, low, pause, bedtime and nap reminders); `AlarmReceiver` also restarts monitoring from it.
- `app/.../Alarm.java`, `app/.../Nap.java`, `app/.../SmartAlarmService.java`: morning alarm, nap start/finish/cancel, and the sensor search for light sleep or nap sleep onset.
- `app/.../SleepReceiver.java`: applies sleep sent by the phone and forwards phone commands to `Commands`.
- `app/.../Commands.java`: applies phone commands (start, stop, check-in, settings, nap, napStop).
- `app/.../StatusPublisher.java`: builds and publishes the watch status the phone dashboard shows.
- `app/.../MainActivity.java`: watch UI (home page plus menu sections, switched by visibility; `Theme` colors, `ScoreRingView`).
- `phone/.../SleepRules.kt`: pure phone rules (main session selection, awake-stage subtraction, permission outcome and state, 7-night history).
- `phone/.../Dashboard.kt`: pure dashboard texts and parsing (`Dashboard`, `WatchStatus`, `WatchCommand`), plus the Data Layer commander and status feed. Dependencies reach `MainActivity` through `AppDeps.current` so tests pass fakes.
- `phone/.../Charts.kt`: Canvas charts for today's score and 7 nights of sleep, the score ring and the dark `Palette`.
- `phone/.../SleepSync.kt`: sync flow. Health Connect sits behind `SleepSource` (`HealthConnectSleepSource`) and the watch behind `WatchPublisher` (`DataLayerPublisher`), so tests pass fakes. Also `SleepWorker`.

## Build and test
```sh
./gradlew :app:testDebugUnitTest :phone:testDebugUnitTest   # JVM unit tests
./gradlew :app:assembleDebug :phone:assembleDebug           # build both APKs
sh test-model.sh                                            # standalone EnergyModel checks, JDK only
./gradlew :app:connectedDebugAndroidTest                    # emulator tests, Wear OS emulator (API 30+)
./gradlew :phone:connectedDebugAndroidTest                  # emulator tests, phone emulator (API 28+)
```
Add `--offline` when there is no network and the dependencies are cached. The first Robolectric run downloads an Android runtime jar from Maven Central.

## Test layers
| Layer | Tools | Files |
|---|---|---|
| Pure rules | JUnit | `EnergyModelUnitTest`, `RulesTest`, `SleepRulesTest`, `DashboardTest` |
| Watch Android code | Robolectric | `StateTest`, `SleepReceiverTest`, `MonitorServiceTest`, `CommandsTest`, `StatusPublisherTest`, `MainActivityTest` |
| Phone screen | Robolectric, fakes through `AppDeps` | `MainActivityTest` |
| Phone sync flow | JUnit + `kotlinx-coroutines-test`, hand-written fakes | `SleepSyncTest` |
| Phone background work | Robolectric + `work-testing` | `SleepWorkerTest` |
| Watch screens end to end | Espresso on a Wear OS emulator | `app/src/androidTest/.../WatchScreensTest` |
| Phone screens end to end | Espresso on a phone emulator, fakes through `AppDeps` (one test uses the real Data Layer with no watch) | `phone/src/androidTest/.../PhoneScreensTest` |

`androidx.health.connect:connect-testing` is not used: every release pins one exact pre-release `connect-client`, and this project uses stable `1.1.0`. Use the `SleepSource` fake instead.

Robolectric shadows `System.currentTimeMillis()` but not `java.time` (`LocalDate.now()`, `LocalTime.now()`). In tests, compute each value with the same API the production code uses.

## Rules for changes
- Put decision logic in `Rules` (watch) or `SleepRules` (phone) as pure functions, and call them from the Android classes. Android classes should only read and write state, sensors, notifications and the Data Layer.
- Android wiring (saved settings, services, sensors, notifications, workers) gets a Robolectric test. Phone code that talks to Health Connect or the watch goes behind `SleepSource` / `WatchPublisher`.
- Every logic change ships with JUnit tests in `app/src/test` or `phone/src/test` that call the production code. Do not copy production logic into a test.
- For a bug, write the failing test first, see it fail, then fix.
- Tests assert the behaviour described in `README.md`, not whatever the code currently returns. Never weaken or delete a test to make it pass.
- Prefer hand-written fakes over mocking libraries.
- Comments only when the code cannot say it: a non-obvious reason or a warning. No narration, no section headers.
- Keep the privacy posture: no `INTERNET` permission, no accounts, no analytics. Sleep data travels only over the paired Data Layer.
- Do not add medical or diagnostic claims to UI text or docs.
- When behaviour changes, update `README.md` in the same change.

## Data contracts
Data Layer path `/energy/sleep` (phone → watch):
- `status`: `ready`, `waiting` or `permission_required`
- `syncedAt` (long, ms): the watch ignores items not newer than its stored `sleepSync`
- `hours` (float), `wake` (long, ms), `recordId` (string): only when `status` is `ready`

Data Layer path `/energy/command` (phone → watch):
- `action`: `start`, `stop`, `checkin`, `settings`, `nap` or `napStop`
- `sentAt` (long, ms): the watch ignores items not newer than its stored `commandAt`
- `checkin` (int, 8 / 0 / -12) for `checkin`; `napWake` (long, ms, at most 3 h ahead) for `nap`; any of `wakeMinute` (int), `targetMinutes` (int), `resting` (float), `alarmOn` (boolean), `alarmWindow` (int: 0 = at the wake time, 15, 30 or 45), `napEarly` (boolean), `napReminder` (boolean) for `settings`

Data Layer path `/energy/status` (watch → phone): `updatedAt`, `score` (-1 when unknown), `bpm` and `sample` (only with a reading), `load`, `running`, `paused`, `sensorActive`, `autoSleep`, `sleep` and `wake` (only with sleep), `wakeMinute`, `targetMinutes`, `bedMinute`, `resting`, `restingSource`, `debt`, `forecastMinute`, `alarmOn`, `alarmWindow`, `alarmNext`, `napMinute` (-1 without a suggestion), `napLimit`, `napFull`, `napDeadline` (0 without a nap), `napAsleepAt` (0 until sleep is detected), `napEarly`, `napReminder`, `napBoost`, `napSlept`, `scoreLog`, `factors` (8 comma-separated ints in `EnergyModel` order: sleep, awake, load, checkin, clock, debt, offset, nap; empty without an estimate), `pauses`, `sleepSource`, `commandAt`, `commandResult` (`ok`, `needs_tap`, `invalid`), `sensorsGranted`, `notificationsGranted` (true below Android 13, where notifications need no permission).

Watch SharedPreferences file `energy`: `sleep`, `wake`, `autoSleep`, `sleepSource`, `manualAt`, `sleepSync`, `sleepStatus`, `sleepHistory`, `load`, `bpm`, `sample`, `checkin`, `checkTime`, `checkinLog`, `lowSince`, `lastAlert`, `lastBedAlert`, `lastPause`, `wakeMinute`, `targetMinutes`, `resting`, `restLows`, `day`, `running`, `paused`, `passiveSupported`, `sensorActive`, `alarmOn`, `alarmWindow`, `alarmNext`, `alarmRang`, `napDeadline`, `napStartedAt`, `napLimit`, `napAsleepAt`, `napSlept`, `napBoost`, `napEarly`, `napReminder`, `lastNapReminder`, `commandAt`, `commandResult`, `scoreLog`. Renaming a key loses existing user data.

Phone SharedPreferences file `companion`: `lastSync`.

## Not covered by unit tests
The real heart-rate hardware, how the watch shows and vibrates notifications, real Health Connect queries (including the Samsung Health source filter), and actual phone-to-watch delivery need a real watch and phone. The device checklist is in `README.md`.

## Watch ADB connection troubleshooting
When deploying to physical hardware over wireless ADB:
- `failed to connect`: ensure watch Wi-Fi is active (disable Bluetooth temporarily on watch to bypass proxying), watch & host share the same subnet, and use the IP:port from the main Wireless debugging screen (NOT the pairing screen port).
- `offline` status: reset host ADB (`adb disconnect && adb kill-server && adb start-server`), forget host on watch under Paired devices, re-pair via `adb pair PAIR_IP:PAIR_PORT`, and reconnect via `adb connect WATCH_IP:DEBUG_PORT`. Verify `adb devices -l` shows `device` before running `adb install`. Detailed steps are in `README.md`.

