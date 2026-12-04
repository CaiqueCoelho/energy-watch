<p align="center">
  <img src="docs/images/icon-512.png" width="128" alt="Energy Watch logo: a red-to-green gauge around a lightning bolt">
</p>

<h1 align="center">Energy Watch</h1>

<p align="center">
  An experimental daily energy estimate for Wear OS, with a phone companion that brings in your sleep from Samsung Health.
</p>

<p align="center">
  <img alt="Wear OS 3+" src="https://img.shields.io/badge/Wear%20OS-3%2B%20(API%2030)-4C82FF">
  <img alt="Phone Android 9+" src="https://img.shields.io/badge/phone-Android%209%2B-66D68C">
  <img alt="Java 17 and Kotlin" src="https://img.shields.io/badge/Java%2017-Kotlin-FFC14D">
  <img alt="MIT license" src="https://img.shields.io/badge/license-MIT-9FB3C8">
</p>

> [!IMPORTANT]
> This is a prototype, not a medical device. The score is an unvalidated heuristic built from sleep, time awake, heart rate and how you say you feel. It does not measure fatigue, stress or recovery.

Java watch app plus Kotlin phone companion for Galaxy Watch Ultra / Wear OS 3+ (API 30+). Portuguese interface. Exact watch model and firmware still need confirmation. Source project, not a signed production APK.

## At a glance

- **A score from 5 to 100 on your wrist**, in a ring that goes red, amber or green, with a "Por que N?" breakdown of every term.
- **Sleep imported automatically** from Samsung Health through Health Connect on the phone. Manual entry is only a fallback.
- **Heart-rate load** from the watch's own passive heart-rate tracking, so the sensor isn't kept on all day.
- **A smart alarm and naps** that try to wake you in a light-sleep moment, with a suggested nap time for the afternoon dip.
- **Gentle nudges**: a low-energy alert, a bedtime reminder, one-minute breathing and quick "how do you feel" check-ins that tune the estimate.
- **A phone dashboard** with today's score chart, 7 nights of sleep, and controls that are sent to the watch.
- **Private by design**: no `INTERNET` permission, no accounts, no analytics. Data stays on the watch and the phone, and sleep travels only over the paired Wear OS Data Layer.

## How it works

```mermaid
flowchart LR
    SH[Samsung Health] --> HC[Health Connect]
    HC -->|every 30 min| P[Phone companion]
    P -->|sleep and commands<br/>Wear OS Data Layer| W[Watch app]
    W -->|status and score| P
    HR[Passive heart rate] --> W
```

| Module | Language | Role |
|---|---|---|
| `:app` | Java 17 | Watch app: heart-rate monitoring, energy score, alerts, smart alarm, naps, manual sleep entry |
| `:phone` | Kotlin | Companion: reads sleep from Health Connect every 30 minutes and sends it to the watch, plus a dashboard |

Both modules share the application ID `com.caique.energy` and must be signed with the same key, or the Data Layer won't deliver between them.

## Getting started

### Requirements
- Android Studio, Android SDK Platform 36 and JDK 17
- A Wear OS 3+ watch (Galaxy Watch) paired through Galaxy Wearable
- An Android phone with Health Connect and Samsung Health

### Build and install
1. Install Android Studio, Android SDK Platform 36 and JDK 17. Open this folder.
2. The Gradle wrapper (Gradle 9.4.1, Android Gradle Plugin 9.2.1) is included. Use `./gradlew` from this folder.
3. Run `./gradlew :app:assembleDebug :phone:assembleDebug` (Windows `gradlew.bat :app:assembleDebug`).
4. Enable developer options and wireless debugging on the watch. Pair using `adb pair WATCH_IP:PAIR_PORT`, then `adb connect WATCH_IP:DEBUG_PORT`. Ports come from the watch's debugging screens.
5. Run `adb -s WATCH_IP:DEBUG_PORT install -r app/build/outputs/apk/debug/app-debug.apk`, or select the watch in Android Studio and Run.
6. Open Energy Watch on the watch and grant sensors and notifications. Monitoring starts by itself. Set wake time and sleep goal. Sleep arrives from the phone (see Automatic sleep setup); "Registrar sono" is only needed when the phone can't send it.
7. Enter your usual resting heart rate if known. The default 65 bpm is an adjustable assumption.

Nothing runs before the app is opened once and the heart-rate permission is granted on the watch. After a force stop, Android blocks the app's alarms and broadcasts until it is opened again. Notifications depend on OS permissions and DND. Checks are inexact 15-minute alarms plus each heart-rate batch; doze can delay them. Passive monitoring and batching remove most of the cost of continuous sensing, but the smart alarm and a nap run both sensors and a wake lock while they are active. Test a full-day battery run before relying on this prototype.

<details>
<summary><strong>Watch ADB connection troubleshooting</strong></summary>

If `adb connect` fails (`failed to connect`) or shows `offline`:

If `adb connect` fails (`failed to connect`) or shows `offline`:

1. **Check Wi-Fi and Bluetooth**:
   - Turn off Bluetooth on the watch temporarily (forces the watch to use direct Wi-Fi instead of the Bluetooth proxy).
   - Confirm the watch and Mac/PC are connected to the exact same Wi-Fi network (not a guest Wi-Fi or isolated hotspot).
   - Keep the watch screen awake throughout pairing and connection.

2. **Verify IP and Port**:
   - The port under **Pair new device** is used **only** for `adb pair`.
   - The connection port is on the **main Wireless debugging** screen for `adb connect`. Ports change when Wireless debugging toggles or reconnects.
   - Quick connection block:
     ```sh
     ADB="$HOME/Library/Android/sdk/platform-tools/adb"
     printf 'Enter the IP:port from the main Wireless debugging screen: '
     read WATCH_ADDRESS
     "$ADB" connect "$WATCH_ADDRESS"
     "$ADB" devices -l
     ```

3. **If connection shows `offline` or fails repeatedly**:
   - Reset ADB on your computer:
     ```sh
     ADB="$HOME/Library/Android/sdk/platform-tools/adb"
     "$ADB" disconnect
     "$ADB" kill-server
     "$ADB" start-server
     ```
   - On the watch:
     - Under **Developer options → Wireless debugging → Paired devices**, select your computer and tap **Forget** (if listed).
     - Toggle Wireless debugging **OFF** and back **ON**.
     - Tap **Pair new device** and keep that screen open.
   - Pair and connect fresh:
     ```sh
     printf 'Pairing IP:port: '
     read PAIR_ADDRESS
     "$ADB" pair "$PAIR_ADDRESS"
     # Enter pairing code when prompted

     printf 'Connection IP:port: '
     read WATCH_ADDRESS
     "$ADB" connect "$WATCH_ADDRESS"
     "$ADB" devices -l
     ```
   - Once `adb devices -l` shows `device` (not `offline`), deploy with:
     ```sh
     "$ADB" -s "$WATCH_ADDRESS" install -r app/build/outputs/apk/debug/app-debug.apk
     ```

</details>

### Automatic sleep setup
Install `phone/build/outputs/apk/debug/phone-debug.apk` on your Android phone and the app APK on your watch. Both modules use the same application ID and must be signed with the same key (build both on the same machine). Pair the devices using Galaxy Wearable.

In Samsung Health settings enable Health Connect sharing and allow Samsung Health to write sleep. Open Energy Watch Companion on the phone, grant read-sleep permission and optional background-read permission, then select Sync now. Wear the watch overnight for Samsung Health to generate sleep records.

The companion checks every 30 minutes using WorkManager, subject to Android scheduling. Background reads require Health Connect support and explicit permission. Without them, opening the companion triggers a foreground sync. A successful phone send means queued in Wear OS Data Layer, not confirmed delivery. Offline updates are retained by Data Layer and delivered after reconnection. The watch also reads the retained item when opened.

Selection uses the latest completed Samsung Health sleep session of at least 90 minutes ending within the last 24 hours, from a paginated query of the last 7 days (from the start of the day a week ago). The same query gives the 7-night history (main session per wake date, -1 for nights without one) sent to the watch with every ready or waiting update for the sleep-debt estimate. Short naps are excluded. Duration excludes awake, awake-in-bed and out-of-bed stages if available, clipped to the session and counted once when they overlap; without stages it uses session duration. This is a main-session approximation, not a total of fragmented sleep. Corrections replace the existing imported value. A manual entry made after that session's wake time takes precedence until a newer session arrives. Successful reads with no qualifying record, or a revoked sleep read permission observed during a sync, invalidate previous automatic sleep on the watch. A background sync without background-read permission sends nothing and keeps the last value. Transient failures retain the last value until it expires. Sleep data contains sensitive health information and is sent only through the paired Wear OS Data Layer.

Additional device checks required: Samsung Health permission and sharing setup; background access unsupported/denied/revoked; offline phone/watch and reconnect; repeated identical imports; corrected/deleted sleep; manual override; no records; delayed morning sync; app reinstall; watch reboot. These integration paths have been reviewed in source but not exercised on hardware.

## Features

### Watch
- Heart rate from Health Services passive monitoring (`PassiveMonitoringClient`), which reuses the watch's own background heart-rate tracking instead of keeping the optical sensor on. Readings arrive in batches and are saved once per batch. Watches without passive heart rate fall back to the heart-rate sensor with 5-minute batched delivery, saved once a minute.
- Automatic monitoring, on until the user pauses it. It starts when the app is first opened with the heart-rate permission, and again after a reboot or an app update. A check every 15 minutes restarts it if it stopped without the user pausing it (for example after the sensor permission came back). "Pausar monitoramento" on the watch, "Pausar" on the phone, or the "Pausar" action of the fallback notification stop it, and it stays paused across app opens, reboots and "Apagar dados" until "Retomar". On watches without passive heart rate, the fallback foreground service restarts by itself if Android kills it, and is started from the reboot broadcast; if Android refuses, a "Toque para iniciar" notification is shown.
- Daily energy estimate, automatic Samsung Health sleep import via Health Connect, with manual entry only as a fallback. When there is no sleep, the watch says why: "Sono pendente: permita a leitura no celular" when the phone lacks the sleep permission, "Sono pendente: o celular ainda não tem a noite" when Samsung Health has no recent night, otherwise "Aguardando sono / registre manualmente".
- Feeling check-ins with a two-hour contribution to the estimate.
- Low-energy notification after ten sustained minutes at <=30 with fresh heart-rate data, two-hour cooldown, and quiet hours.
- One-minute guided breathing with cancellation. When it ends, the dialog asks "Como você se sente?" with "Com energia", "Normal" and "Cansado" buttons that save the same check-in as "Como estou?", or "Pular" to close without one.
- Watch screens: the home screen shows a score ring colored by the estimate (red below 30, amber below 60, green from 60), the reason lines, sleep source, heart rate, bedtime goal, any missing permissions with "Permitir", the monitoring button and "Menu". The menu opens Bem-estar (check-in, breathing, next pause), Soneca, Sono e despertador (forecast and alarm, sleep entry, wake time, smart alarm, sleep goal) and Ajustes (resting heart rate, battery, "Apagar dados", disclaimer). Each section has "‹ Voltar"; back goes from a section to the menu, then to home.
- Wake-time / sleep-goal settings and a notification within 30 minutes of the planned bedtime. Bedtime fits whole 90-minute cycles plus 15 minutes to fall asleep (at least four cycles), and moves earlier by up to one hour of extra need when earlier nights fell short of the goal.
- Forecast: the first time, before bedtime, the estimate is expected to reach 30 or less ("Cansaço previsto por volta de HH:MM"), assuming today's load stays as it is.
- Smart alarm ("Despertador inteligente"): off by default. Choose a 15, 30 or 45 minute window (30 by default) that ends at the wake time. At the start of the window the watch turns on the heart-rate and motion sensors, for that window only. After three minutes of baseline it rings as soon as a minute shows movement at least twice the baseline and at least 0.15 m/s², or a heart rate 5 bpm above the baseline. If neither happens, or the sensors give nothing (watch off the wrist, sensor permission missing), it rings at the wake time. It rings once per window with a full-screen alarm and vibration until "Acordei" is tapped (at most 5 minutes), then schedules the next day. "No horário, sem antecipar" turns the alarm on without the early window: it rings at the wake time only. Alarms are exact alarm clocks, set again after reboot, time or time-zone changes, app updates, and wake-time or alarm changes.
- Nap ("Soneca"). The suggested start is 7.5 hours after the wake time, the bottom of the afternoon dip in the estimate. The suggested limit is 20 minutes of sleep (35 minutes in bed, with 15 to fall asleep), or a full 90-minute cycle (105 minutes in bed) when last night was at least 90 minutes under the sleep goal. A nap must end at least 7 hours before bedtime: a full cycle that does not fit falls back to 20 minutes, and without room for 20 minutes there is no suggestion. The suggestion disappears 2 hours after its start. The watch shows a dial (the day from wake time to bedtime, the nap window and now) with "Soneca sugerida: 14:30" and "Até 20 min de sono (35 min deitado)". Without a suggestion, the dial's center shows today's nap ("18 min", "soneca de hoje"), otherwise the time left until bedtime ("5h20", "até deitar"), or the wake time after bedtime ("07:00", "acordar"); the phone shows a timeline with the same window.
  - "Iniciar soneca" (watch) or "Iniciar soneca no relógio" (phone) asks for the latest wake time, prefilled with now plus the suggested time in bed, at most 3 hours ahead. The watch then turns on the heart-rate and motion sensors until that time. Sleep is taken to start at the first of 5 straight minutes with movement under 0.15 m/s² and a heart rate under the first 3 minutes' median + 5 bpm ("Soneca: adormecendo…", then "dormindo há N min").
  - "Acordar antes no sono leve" (on by default): a 20-minute nap rings once 20 minutes of sleep are reached, or from 10 minutes of sleep on a light-sleep minute (the smart alarm's movement and heart-rate rule, with the nap's own sleep as baseline). A full cycle rings on a light-sleep minute from 75 minutes of sleep, or at 105 minutes of sleep. Switched off, or when no sleep was detected, it rings at the chosen time. It never rings after the chosen time. The ring is the same full-screen alarm, titled "Fim da soneca".
  - Minutes asleep add up into today's nap, which adds +4 to the estimate from 10 minutes and +8 from 60 minutes, until midnight ("Soneca de hoje: 18 min (+4 na energia)").
  - "Lembrar da soneca" (off by default) sends one watch notification, "Boa hora para uma soneca", in the 30 minutes after the suggested start while monitoring is on, at most once every 12 hours.
  - "Cancelar soneca" on the watch or phone stops the nap without ringing.
- Permission line on the watch home screen: hidden once sensors and notifications are granted, otherwise it says what is missing and what stops working, with a "Permitir" button. After Android stops showing the request dialog, the button becomes "Abrir configurações" and opens the app's settings.
- Local preferences only, deletion control, no network permission, no accounts or API keys.

### Phone dashboard and watch actions
The companion uses a dark theme with a header, four tabs at the bottom (Hoje, Sono, Soneca, Ajustes) and the feedback bar just above the tabs.
- Hoje:
  - Relógio agora: a ring and number for the latest estimate, colored like the watch (red below 30, amber below 60, green from 60), then today's load, monitoring on or off, sleep source, bedtime goal (with the sleep debt when there is one), the tiredness forecast, the resting heart rate and its source (aprendida, ajustada or padrão), and the smart alarm window, with how long ago the watch sent them. The heart-rate line explains its state: monitoring stopped (with a "Medir frequência cardíaca" button that starts it), waiting for the first reading, sensor unavailable, a reading older than 15 minutes, or the latest reading.
  - Como você está?: a check-in (com energia, normal, cansado).
  - Energia hoje: today's estimate, logged by the watch at most every 15 minutes while monitoring is on (up to 96 points, reset at midnight).
- Sono:
  - Sono nos últimos 7 dias: main Samsung Health session per wake date (90 minutes or longer, awake stages removed), with the average and the watch's sleep goal.
  - Sincronização: "Sincronizar agora" is disabled with a spinner while it runs, then shows the result (sent, no recent night, permission needed, Health Connect missing or failure) and the time of the last successful send.
- Soneca:
  - Soneca: a timeline from wake time to bedtime with the suggested nap window, "Melhor horário" and the sleep limit, the nap in progress ("Adormecendo…" or "Dormindo há N min · acorda até HH:MM"), today's nap and its boost, "Iniciar soneca no relógio" or "Cancelar soneca", and the "Acordar antes" and "Lembrete" switches.
  - Despertador: the watch alarm ("⏰ Toca às 07:00", "⏰ Toca entre 06:30 e 07:00, num momento de sono leve" or "Despertador desligado"), "Horário" (a time picker that sets the wake time and turns the alarm on), "Ligar"/"Desligar", "Acordar antes no sono leve" (on uses a 30-minute window, off rings at the time only) and, while it is on, "Janela" (15, 30 or 45 min). The alarm time is also the wake time used by the estimate.
- Ajustes:
  - Permissões: shows "✓ Permissões concedidas" and hides the authorize button once sleep read and, where the phone supports it, background read are granted. With only sleep read it offers "Autorizar leitura em segundo plano". Below it, a second line shows the watch's own permissions (heart-rate sensors and notifications) once the watch has reported them, and says to tap Permitir on the watch when something is missing. The watch resends this when its permissions change while the app is open.
  - Monitoramento: the monitoring state ("✓ Monitoramento automático ligado" with "Pausar", "Pausado por você" with "Retomar", or "Parado: abra o Energy Watch no relógio" with "Iniciar").
  - Ajustes: sleep goal (6–10 h), resting heart rate (40–100 bpm) and Privacidade.
- Every action to the watch shows its effect on the screen right away (a switch flips, the alarm text changes), disables the button that sent it, and shows a bar at the bottom with a spinner and "Enviado. Aguardando o relógio…" until the watch confirms, refuses, or asks for a tap. If sending fails, the screen goes back to the watch's values with "✕ Não foi possível enviar ao relógio". After 20 seconds without an answer the spinner stops, the screen shows the watch's last values, and the bar says "O relógio ainda não respondeu. O comando é aplicado quando ele reconectar." Once the outcome is known (confirmed, refused, failed or no answer), the bar hides itself after 4 seconds. A nap time more than 3 hours ahead shows "✕ Escolha um horário nas próximas 3 horas" in the same bar, which also hides after 4 seconds.

The watch sends its status to the phone when monitoring starts or stops, when the score moves 3 points or every 30 minutes while monitoring, when a nap starts, detects sleep or ends, after sleep arrives, after a phone action and after changes made on the watch. Phone actions travel as Data Layer items, so they arrive after reconnection and each one is applied once. On watches with passive heart rate, "Iniciar" from the phone starts monitoring directly. On watches without it, Android 12 and later do not let a watch start a health foreground service from the background, so the watch posts a notification and tapping it starts monitoring.

Additional device checks: the watch menu and back navigation (including swipe back), the breathing check-in buttons on a round screen, the phone tabs and the feedback bar hiding, status reaching the phone while monitoring, watch actions while disconnected and after reconnecting, the start notification on the watch, chart layout on small and large phones, status bar padding with edge-to-edge.

## Model and limitations
The explicit heuristic is `clamp(55 + 5 * min(sleepHours,10) - 3.2 * awakeHours - min(load,25) + checkin + bodyClock(awakeHours) - min(12, 1.5 * debtHours) + offset + napBoost, 5,100)`.
- `bodyClock` is an early-afternoon dip of up to 8 points centred 7.5 hours after waking (spread 1.25 h), plus an early-evening lift of up to 5 points centred 11.5 hours after waking (spread 1.5 h).
- `debtHours` sums how far each earlier night of the last 7 fell short of the sleep goal. Last night is left out because it already counts as `sleepHours`. The history is ignored once it is more than two days old.
- `offset` learns from check-ins. Each check-in records how far the estimate without any check-in was from 80 (com energia), 60 (normal) or 35 (cansado). After three check-ins, half the average of the last ten is applied, capped at ±10.
- Check-ins also contribute +8 / 0 / -12 for two hours.
- Load accumulates elevated HR above the resting HR +15. Each gap between readings counts for at most ten minutes, because passive readings can be minutes apart.
- Resting HR is the value set by the user. Without one, it is the median of the lowest reading of each of the last 7 nights (a night needs at least three readings between bedtime and wake time; at least three nights; clamped to 40–100). Without that, it is 65.
- A reading counts as fresh for 15 minutes, since batches can arrive late. Stale/missing sensor data prevent low-energy alerts, but the displayed clock-based estimate can still change.
- `napBoost` is +4 after 10 minutes of nap sleep today and +8 after 60 minutes, otherwise 0, and resets at midnight. It also delays the forecast and the suggested pauses.
- "Por que N?" under the estimate on the watch and on the phone lists each term rounded, from the 55 base and then by impact: sono, tempo acordado, esforço (frequência cardíaca), queda da tarde or energia do fim do dia (`bodyClock`), dívida de sono, "você disse" (check-in), ajuste pelos seus check-ins (`offset`) and soneca de hoje. Zero terms are left out, rounding is absorbed by the largest term so the lines add up, and "(limitado a 5)" or "(limitado a 100)" appears when the clamp applies. It is hidden while there is no estimate.
- Load resets at local midnight. Sleep survives midnight and expires 24 hours after wake time.

This formula is unvalidated. It does not reproduce Garmin Body Battery, measure HRV, distinguish emotional stress from physical exertion, or establish that the wearer is tired. Feedback should be compared with real subjective fatigue before changing thresholds. Bedtime derives from the user's target and recent shortfall, with no other sleep-need inference. The smart alarm's light-sleep detection and the nap's sleep-onset and light-sleep detection are rough wrist-motion and heart-rate heuristics with untuned thresholds, not sleep staging. The nap timing, limits and boost are untested assumptions. The breathing exercise never adds automatic energy credit.

Not yet implemented: Samsung Energy Score import, long-term history beyond 7 nights, watch-face complications and calibrated HRV-based recovery. Samsung SDK integration would require a phone module and, for distribution through Samsung SDKs, partner approval. Health Connect is the route used for sleep import on the phone.

## Testing
Run `./gradlew :app:testDebugUnitTest :phone:testDebugUnitTest` for the JVM unit tests: pure rule tests (`EnergyModelUnitTest`, `RulesTest`, `SleepRulesTest`, `DashboardTest`), Robolectric tests of the watch's saved state, readings, heart-rate feeds, sleep receiver, monitor service, smart alarm, naps, monitoring, phone commands, status and screen (`StateTest`, `ReadingsTest`, `SensorHeartFeedTest`, `HeartListenerTest`, `SleepReceiverTest`, `MonitoringTest`, `MonitorServiceTest`, `ChecksTest`, `AlarmTest`, `AlarmReceiverTest`, `SmartAlarmServiceTest`, `NapTest`, `WakeActivityTest`, `CommandsTest`, `StatusPublisherTest`, `MainActivityTest`), and phone sync, worker and screen tests with a fake Health Connect and watch (`SleepSyncTest`, `SleepWorkerTest`, `MainActivityTest`). `sh test-model.sh` runs 12 standalone model checks with only a JDK. Emulator tests drive the real screens with Espresso: `./gradlew :app:connectedDebugAndroidTest` on a Wear OS emulator (`WatchScreensTest`: home ring, menu, back and "‹ Voltar", check-in, breathing with its check-in buttons and "Pular") and `./gradlew :phone:connectedDebugAndroidTest` on a phone emulator (`PhoneScreensTest`: tabs, the feedback bar hiding after a confirmation, after the 20-second timeout and after the nap-time error, and once with the real Data Layer and no watch). The breathing tests wait the full minute. Both modules compile with `./gradlew :app:assembleDebug :phone:assembleDebug`, but they have not been exercised on real hardware. Real-device checks remain required.

```sh
./gradlew :app:testDebugUnitTest :phone:testDebugUnitTest   # JVM unit tests
sh test-model.sh                                            # standalone model checks, JDK only
./gradlew :app:connectedDebugAndroidTest                    # Wear OS emulator
./gradlew :phone:connectedDebugAndroidTest                  # phone emulator
```

<details>
<summary><strong>Device checklist</strong></summary>

Device checklist: denied/revoked sensor and notification permissions; watch removed; stale readings; round-screen scrolling; screen off for 30 minutes; ten-minute low threshold and two-hour cooldown; bedtime crossing midnight; pause and resume from the watch, the phone and the notification; monitoring back without a tap after reboot, app update and process kill; paused monitoring staying paused after reboot and "Apagar dados"; the fallback service restarting after being killed and starting from the reboot broadcast on Android 14/15; battery consumption with and without monitoring. Passive heart rate: that the Galaxy Watch reports it, how often batches arrive with Samsung Health's heart-rate setting on "continuous" and on "every 10 minutes", and that the sensor fallback starts when it does not. Smart alarm: rings early when already moving, at the wake time when still or off the wrist, full-screen over the watch face and in bedtime mode, after a reboot before and inside the window, once per morning, battery used during the window, and whether the movement and heart-rate thresholds match real light sleep. Nap: start from the watch and from the phone with the watch screen off (the sensors start through an alarm clock), sleep onset detected after lying still, early ring with "Acordar antes" on, ring at the chosen time with it off and when awake the whole time, cancel from both sides, reboot during a nap, the reminder notification, and the dial and timeline layout. No claim of medical validation.

</details>

## References
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://developer.android.com/reference/android/hardware/Sensor#TYPE_HEART_RATE
- https://developer.samsung.com/health/health-connect-faq.html
- https://developer.samsung.com/health/data/process.html

Target SDK 35 is pinned for this development build. Revisit current Play publication target requirements, permissions and health declarations before distribution.

## License
MIT. See [`LICENSE`](LICENSE).
