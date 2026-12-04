# CLAUDE.md

@AGENTS.md

## Claude Code notes
- Run `./gradlew --offline :app:testDebugUnitTest :phone:testDebugUnitTest` after any code change and read the XML under `*/build/test-results/` when something fails; `-q` output hides the failing test name.
- This folder is not a git repository, so check your own edits before reporting done.
- Before finishing, scan your changes for comment lines and remove any that only narrate.

## Watch ADB connection troubleshooting
When deploying to the Wear OS watch via wireless debugging:
- If connection fails (`failed to connect`) or ports changed:
  - Turn off Bluetooth on watch temporarily to force Wi-Fi connection.
  - Ensure watch and host machine are on the same Wi-Fi network.
  - Keep watch screen awake. Use the IP:port from the main Wireless debugging screen (NOT the "Pair new device" screen).
- If watch status shows `offline`:
  1. Reset ADB on host: `adb disconnect && adb kill-server && adb start-server`
  2. On watch: Forget paired host under Wireless debugging -> Paired devices, toggle Wireless debugging off/on, and tap "Pair new device".
  3. Pair again: `adb pair WATCH_IP:PAIR_PORT` (enter 6-digit code).
  4. Connect: `adb connect WATCH_IP:DEBUG_PORT` (from main Wireless debugging screen).
  5. Verify `adb devices -l` shows `device` before installing: `adb -s WATCH_IP:DEBUG_PORT install -r app/build/outputs/apk/debug/app-debug.apk`

